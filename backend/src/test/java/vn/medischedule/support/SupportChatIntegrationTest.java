package vn.medischedule.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.security.JwtService;
import vn.medischedule.auth.service.AuthService;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Tích hợp chat CSKH trên DB qa_*: ngữ nghĩa SQL (mở lại hội thoại đóng, nhận phụ trách có điều kiện, bộ đếm nguyên tử
 * khi gửi song song — TL Action Item 2), SSE nhân viên nhận event sau khi khách gửi và quyền 401/403 (Action Item 4).
 * Không đặt @Transactional trên lớp (cần commit thật để AFTER_COMMIT phát SSE).
 */
@SpringBootTest
@AutoConfigureMockMvc
class SupportChatIntegrationTest {

    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired JwtService jwt;

    final String run = Long.toString(System.nanoTime(), 36);
    final List<Long> userIds = new ArrayList<>();
    final List<String> visitorTokens = new ArrayList<>();
    String supportA;
    String supportB;
    String admin;
    String doctor;
    String patient;
    Long supportAId;
    Long supportBId;
    Long patientId;
    User patientUser;

    @DynamicPropertySource
    static void qaDatabaseOnly(DynamicPropertyRegistry registry) {
        String url = System.getenv("DB_URL");
        if (url == null || System.getenv("SPRING_FLYWAY_URL") != null
                || !url.matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1)(:\\d+)?/qa_\\w+(\\?.*)?")) {
            throw new IllegalStateException("Test tích hợp chỉ chạy trên DB qa_*. Dùng lệnh INTEGRATION_TEST_COMMAND "
                    + "trong .claude/PROJECT/stack-and-commands.md");
        }
        registry.add("spring.datasource.url", () -> url);
    }

    @BeforeEach
    void setUp() {
        User a = user("sa", RoleCode.SUPPORT);
        User b = user("sb", RoleCode.SUPPORT);
        User p = user("pt", RoleCode.PATIENT);
        patientUser = p;
        supportAId = a.getId();
        supportBId = b.getId();
        patientId = p.getId();
        supportA = jwt.issue(a);
        supportB = jwt.issue(b);
        admin = jwt.issue(user("ad", RoleCode.ADMIN));
        doctor = jwt.issue(user("dr", RoleCode.DOCTOR));
        patient = jwt.issue(p);
    }

    @AfterEach
    void cleanUp() {
        List<Long> convIds = new ArrayList<>(jdbc.queryForList(
                "SELECT id FROM support_conversations WHERE patient_user_id = ANY(?) OR assignee_id = ANY(?)",
                Long.class, ids(), ids()));
        for (String t : visitorTokens) {
            convIds.addAll(jdbc.queryForList("SELECT id FROM support_conversations WHERE visitor_token_hash = "
                    + "encode(sha256(convert_to(lower(?), 'UTF8')), 'hex')", Long.class, t));
        }
        for (Long id : convIds) {
            jdbc.update("DELETE FROM support_messages WHERE conversation_id = ?", id);
            jdbc.update("DELETE FROM support_conversations WHERE id = ?", id);
        }
        for (Long id : userIds) {
            jdbc.update("DELETE FROM patient WHERE owner_user_id = ?", id); // hồ sơ tự tạo khi đăng ký (QA)
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    /** AC-01, AC-03, AC-20: nhân viên mở SSE, khách vãng lai gửi tin → nhân viên nhận event message + conversation. */
    @Test
    void staffStreamReceivesVisitorMessageAfterCommit() throws Exception {
        MvcResult stream = mvc.perform(auth(get("/api/support/stream"), supportA)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON))
                .andReturn();
        assertThat(stream.getRequest().isAsyncStarted()).isTrue();
        assertThat(stream.getResponse().getStatus()).isEqualTo(200);

        String token = visitor();
        JsonNode sent = body(mvc.perform(visitorReq(post("/api/public/support/messages"), token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Cho hỏi giá khám tổng quát\"}"))
                .andReturn(), 201);
        assertThat(sent.get("sender").asText()).isEqualTo("CUSTOMER");

        // Hub ghi sự kiện trên luồng riêng: chờ tối đa 3 giây
        String events = "";
        for (int i = 0; i < 30 && !events.contains("event:conversation"); i++) {
            Thread.sleep(100);
            events = stream.getResponse().getContentAsString(StandardCharsets.UTF_8);
        }
        assertThat(events).contains("event:message").contains("Cho hỏi giá khám tổng quát")
                .contains("event:conversation").contains("\"unreadConversations\"");

        JsonNode list = body(mvc.perform(auth(get("/api/support/conversations"), supportA)).andReturn(), 200);
        JsonNode row = find(list.get("content"), sent);
        assertThat(row.get("status").asText()).isEqualTo("NEW");
        assertThat(row.get("customerKind").asText()).isEqualTo("VISITOR");
        assertThat(row.get("staffUnread").asInt()).isEqualTo(1);
    }

    /** AC-12, AC-24: vai trò khác SUPPORT/ADMIN bị 403 ở endpoint nhân viên (kể cả stream); khách không token 401. */
    @Test
    void permissions() throws Exception {
        assertThat(status(auth(get("/api/support/stream"), doctor).accept(MediaType.TEXT_EVENT_STREAM,
                MediaType.APPLICATION_JSON))).isEqualTo(403);
        assertThat(status(auth(get("/api/support/conversations"), patient))).isEqualTo(403);
        assertThat(status(get("/api/support/conversations"))).isEqualTo(401);
        assertThat(status(auth(get("/api/support/unread-count"), admin))).isEqualTo(200);
        assertThat(status(auth(post("/api/public/support/messages"), doctor).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"x\"}"))).isEqualTo(403);
        // JWT hỏng trên endpoint khách → 401, không âm thầm thành khách vãng lai (TL Action Item 1)
        assertThat(status(visitorReq(get("/api/public/support/conversation"), visitor())
                .header("Authorization", "Bearer hong"))).isEqualTo(401);
        assertThat(status(get("/api/public/support/conversation"))).isEqualTo(400);
    }

    /** AC-13: khách vãng lai B không thấy hội thoại của A. */
    @Test
    void visitorCannotSeeAnotherVisitorsConversation() throws Exception {
        String a = visitor();
        body(mvc.perform(visitorReq(post("/api/public/support/messages"), a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Bí mật của A\"}")).andReturn(), 201);

        JsonNode mine = body(mvc.perform(visitorReq(get("/api/public/support/conversation"), a)).andReturn(), 200);
        assertThat(mine.get("messages")).hasSize(1);
        JsonNode other = body(mvc.perform(visitorReq(get("/api/public/support/conversation"), visitor())).andReturn(), 200);
        assertThat(other.get("conversation").isNull()).isTrue();
        assertThat(other.get("messages")).isEmpty();
    }

    /** AC-17, AC-18: hai nhân viên cùng trả lời hội thoại Mới → cả hai tin lưu, chỉ người khoá trước được phụ trách. */
    @Test
    void concurrentStaffRepliesClaimOnce() throws Exception {
        long convId = patientConversation("Tôi cần hỗ trợ đổi lịch");

        List<Future<Integer>> results = parallel(List.of(
                () -> status(auth(post("/api/support/conversations/" + convId + "/messages"), supportA)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"A trả lời\"}")),
                () -> status(auth(post("/api/support/conversations/" + convId + "/messages"), supportB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"B trả lời\"}"))));
        for (Future<Integer> f : results) {
            assertThat(f.get()).isEqualTo(201);
        }

        Map<String, Object> conv = jdbc.queryForMap("SELECT * FROM support_conversations WHERE id = ?", convId);
        List<Map<String, Object>> staffMsgs = jdbc.queryForList("SELECT * FROM support_messages "
                + "WHERE conversation_id = ? AND sender_type = 'STAFF' ORDER BY id", convId);
        assertThat(staffMsgs).hasSize(2);
        assertThat(conv.get("status")).isEqualTo("OPEN");
        // Người gửi tin STAFF đầu tiên (id nhỏ hơn) là người phụ trách
        assertThat(conv.get("assignee_id")).isEqualTo(staffMsgs.get(0).get("staff_user_id"));
        assertThat(conv.get("assignee_id")).isIn(supportAId, supportBId);
        assertThat(((Number) conv.get("customer_unread")).intValue()).isEqualTo(2);
        assertThat(((Number) conv.get("staff_unread")).intValue()).isZero();
    }

    /** TL Action Item 2: khách gửi song song 8 tin → đếm chưa đọc phía nhân viên đúng 8, không mất cập nhật. */
    @Test
    void concurrentCustomerMessagesKeepCounterExact() throws Exception {
        long convId = patientConversation("tin 0");
        jdbc.update("UPDATE support_conversations SET staff_unread = 0 WHERE id = ?", convId);
        List<java.util.concurrent.Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            String b = "{\"body\":\"tin " + i + "\"}";
            tasks.add(() -> status(auth(post("/api/public/support/messages"), patient)
                    .contentType(MediaType.APPLICATION_JSON).content(b)));
        }
        for (Future<Integer> f : parallel(tasks)) {
            assertThat(f.get()).isEqualTo(201);
        }
        Integer unread = jdbc.queryForObject("SELECT staff_unread FROM support_conversations WHERE id = ?",
                Integer.class, convId);
        assertThat(unread).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations WHERE patient_user_id = ?",
                Integer.class, patientId)).isEqualTo(1);

        // GĐ-09: tin thứ 11 trong 60 giây → 429 (đã có 9 tin)
        assertThat(status(auth(post("/api/public/support/messages"), patient).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"tin 9\"}"))).isEqualTo(201);
        assertThat(status(auth(post("/api/public/support/messages"), patient).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"tin 10\"}"))).isEqualTo(429);
    }

    /** AC-10, AC-22: đóng → khách nhắn lại → về NEW, bỏ người phụ trách, giữ lịch sử, cùng một hội thoại. */
    @Test
    void customerMessageReopensClosedConversation() throws Exception {
        long convId = patientConversation("Xin chào");
        body(mvc.perform(auth(post("/api/support/conversations/" + convId + "/messages"), supportA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Chào anh\"}")).andReturn(), 201);
        JsonNode closed = body(mvc.perform(auth(post("/api/support/conversations/" + convId + "/close"), supportA))
                .andReturn(), 200);
        assertThat(closed.get("status").asText()).isEqualTo("CLOSED");
        assertThat(closed.get("assignee").get("id").asLong()).isEqualTo(supportAId);

        body(mvc.perform(auth(post("/api/public/support/messages"), patient).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Em hỏi thêm\"}")).andReturn(), 201);

        Map<String, Object> conv = jdbc.queryForMap("SELECT * FROM support_conversations WHERE patient_user_id = ?",
                patientId);
        assertThat(((Number) conv.get("id")).longValue()).isEqualTo(convId);
        assertThat(conv.get("status")).isEqualTo("NEW");
        assertThat(conv.get("assignee_id")).isNull();
        JsonNode thread = body(mvc.perform(auth(get("/api/public/support/conversation"), patient)).andReturn(), 200);
        assertThat(thread.get("messages")).hasSize(3);
        assertThat(thread.get("conversation").get("staffReplied").asBoolean()).isTrue();
        // GĐ-04: khách không thấy id / tên nhân viên
        assertThat(thread.get("messages").get(1).has("staffId")).isFalse();
        assertThat(thread.get("messages").get(1).has("staffName")).isFalse();

        JsonNode detail = body(mvc.perform(auth(get("/api/support/conversations/" + convId), admin)).andReturn(), 200);
        assertThat(detail.get("customer").get("kind").asText()).isEqualTo("PATIENT");
        assertThat(detail.get("customer").get("email").asText()).startsWith("qa_sc_pt_");
    }

    // ================= QA bổ sung (docs/tests/support-chat-test-plan.md) =================

    /** TC-01, TC-08, TC-10, TC-24 (AC-01, 04, 05, 11): vãng lai gửi, lưu hash, đọc lại cùng mã, chưa đọc + read. */
    @Test
    void visitorHistoryUnreadAndRead() throws Exception {
        String v = visitor();
        String ip = nextIp();
        send(v, ip, "Xin chào", 201);
        send(v, ip, "Cho hỏi giờ làm việc", 201);
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM support_conversations WHERE visitor_token_hash = "
                + "encode(sha256(convert_to(lower(?), 'UTF8')), 'hex')", v);
        long convId = ((Number) row.get("id")).longValue();
        assertThat((String) row.get("visitor_token_hash")).hasSize(64).isNotEqualTo(v);
        assertThat(row.get("patient_user_id")).isNull();
        assertThat(row.get("status")).isEqualTo("NEW");
        assertThat(((Number) row.get("staff_unread")).intValue()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations WHERE visitor_token_hash = ?",
                Integer.class, v)).isZero();

        staffSend(convId, supportA, "Chào bạn", 201);
        staffSend(convId, supportA, "Phòng khám mở 7h-17h", 201);

        JsonNode thread = customerThread(v, ip, "");
        assertThat(thread.get("conversation").get("id").asLong()).isEqualTo(convId);
        assertThat(thread.get("conversation").get("customerUnread").asInt()).isEqualTo(2);
        assertThat(thread.get("hasMore").asBoolean()).isFalse();
        assertThat(bodies(thread.get("messages")))
                .containsExactly("Xin chào", "Cho hỏi giờ làm việc", "Chào bạn", "Phòng khám mở 7h-17h");
        assertThat(thread.get("messages").get(2).get("sender").asText()).isEqualTo("STAFF");

        assertThat(status(withIp(post("/api/public/support/read").header("X-Visitor-Token", v), ip))).isEqualTo(204);
        assertThat(customerThread(v, ip, "").get("conversation").get("customerUnread").asInt()).isZero();

        // Tải lại trang (cùng mã) rồi gửi tiếp → cùng hội thoại (GĐ-06)
        send(v, ip, "Cảm ơn", 201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_messages WHERE conversation_id = ?",
                Integer.class, convId)).isEqualTo(5);
    }

    /** TC-02 (AC-01): thiếu / sai dạng X-Visitor-Token → 400 ở cả 4 endpoint khách, không tạo hội thoại. */
    @Test
    void visitorTokenRequiredOnEveryCustomerEndpoint() throws Exception {
        long before = jdbc.queryForObject("SELECT count(*) FROM support_conversations", Long.class);
        for (String token : new String[]{null, "abc"}) {
            List<MockHttpServletRequestBuilder> calls = List.of(
                    post("/api/public/support/messages").contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}"),
                    get("/api/public/support/conversation"),
                    post("/api/public/support/read"),
                    get("/api/public/support/stream").accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON));
            for (MockHttpServletRequestBuilder c : calls) {
                if (token != null) {
                    c.header("X-Visitor-Token", token);
                }
                MvcResult r = mvc.perform(withIp(c, nextIp())).andReturn();
                assertThat(r.getResponse().getStatus()).as(r.getRequest().getRequestURI()).isEqualTo(400);
                assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("VISITOR_TOKEN_REQUIRED");
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations", Long.class)).isEqualTo(before);
    }

    /** TC-17, TC-18, TC-86 (AC-08): rỗng / khoảng trắng / > 2.000 → 400; đúng 2.000, emoji, HTML lưu nguyên văn. */
    @Test
    void blankTooLongAndBoundaryBodies() throws Exception {
        String v = visitor();
        String ip = nextIp();
        for (String bad : new String[]{"{\"body\":\"\"}", "{\"body\":\"   \\n\\t \"}", "{}"}) {
            MvcResult r = mvc.perform(withIp(post("/api/public/support/messages").header("X-Visitor-Token", v)
                    .contentType(MediaType.APPLICATION_JSON).content(bad), ip)).andReturn();
            assertThat(r.getResponse().getStatus()).as(bad).isEqualTo(400);
        }
        assertThat(customerThread(v, ip, "").get("conversation").isNull()).isTrue();

        MvcResult tooLong = mvc.perform(withIp(post("/api/public/support/messages").header("X-Visitor-Token", v)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("body", "a".repeat(2001)))), ip))
                .andReturn();
        assertThat(tooLong.getResponse().getStatus()).isEqualTo(400);
        assertThat(tooLong.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("2.000");

        String max = "ệ".repeat(2000);
        String emoji = "a".repeat(1998) + "😊"; // 2.000 code unit UTF-16, 1.999 ký tự Postgres
        String html = "<script>alert(1)</script>";
        send(v, ip, max, 201);
        send(v, ip, emoji, 201);
        send(v, ip, "  abc  ", 201);
        send(v, ip, html, 201);
        assertThat(bodies(customerThread(v, ip, "").get("messages"))).containsExactly(max, emoji, "abc", html);

        long convId = visitorConv(v);
        MvcResult staffBlank = mvc.perform(auth(post("/api/support/conversations/" + convId + "/messages"), supportA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"   \"}")).andReturn();
        assertThat(staffBlank.getResponse().getStatus()).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_messages WHERE conversation_id = ? "
                + "AND sender_type = 'STAFF'", Integer.class, convId)).isZero();
    }

    /** TC-11, TC-38, TC-70 (AC-05, 16, GĐ-09): 55 tin nhân viên (không bị giới hạn 10/phút), phân trang hai phía. */
    @Test
    void pagingBothSidesAndStaffNotRateLimited() throws Exception {
        String v = visitor();
        String ip = nextIp();
        send(v, ip, "tin khách", 201);
        long convId = visitorConv(v);
        for (int i = 1; i <= 55; i++) {
            staffSend(convId, supportA, "nv " + i, 201);
        }
        JsonNode p1 = customerThread(v, ip, "?size=50");
        assertThat(p1.get("messages")).hasSize(50);
        assertThat(p1.get("hasMore").asBoolean()).isTrue();
        assertThat(p1.get("messages").get(49).get("body").asText()).isEqualTo("nv 55");
        long oldest = p1.get("messages").get(0).get("id").asLong();
        JsonNode p2 = customerThread(v, ip, "?size=50&before=" + oldest);
        assertThat(p2.get("hasMore").asBoolean()).isFalse();
        assertThat(bodies(p2.get("messages"))).containsExactly("tin khách", "nv 1", "nv 2", "nv 3", "nv 4", "nv 5");

        JsonNode s1 = body(mvc.perform(auth(get("/api/support/conversations/" + convId + "/messages?size=50"), supportB))
                .andReturn(), 200);
        assertThat(s1.get("hasMore").asBoolean()).isTrue();
        JsonNode last = s1.get("messages").get(49);
        assertThat(last.get("staffId").asLong()).isEqualTo(supportAId);
        assertThat(last.get("staffName").asText()).isEqualTo("QA sa");
        JsonNode s2 = body(mvc.perform(auth(get("/api/support/conversations/" + convId + "/messages?size=50&before="
                + s1.get("messages").get(0).get("id").asLong()), supportB)).andReturn(), 200);
        assertThat(s2.get("messages")).hasSize(6);
        assertThat(s2.get("hasMore").asBoolean()).isFalse();
    }

    /** TC-04, TC-13, TC-15 (AC-02, 06, 07): đăng nhập thật, đăng nhập lại thấy hội thoại cũ, không gộp hội thoại vãng lai. */
    @Test
    void patientHistoryOnNewLoginAndNoMergeWithVisitor() throws Exception {
        String email = "qa_sc_reg_" + run + "@example.com";
        JsonNode reg = body(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "Qa@12345",
                        "fullName", "QA Bệnh Nhân Chat", "phone", phone())))).andReturn(), 201);
        long pid = reg.get("user").get("id").asLong();
        userIds.add(pid);
        String jwt1 = reg.get("accessToken").asText();

        String v = visitor();
        String ip = nextIp();
        send(v, ip, "tin vãng lai", 201);
        long visitorConvId = visitorConv(v);

        // Đăng nhập trên cùng trình duyệt: FE lẽ ra không gửi mã, nhưng nếu gửi thừa thì JWT vẫn thắng
        JsonNode empty = body(mvc.perform(auth(get("/api/public/support/conversation"), jwt1)
                .header("X-Visitor-Token", v)).andReturn(), 200);
        assertThat(empty.get("conversation").isNull()).isTrue();
        assertThat(empty.get("messages")).isEmpty();
        body(mvc.perform(auth(post("/api/public/support/messages"), jwt1).header("X-Visitor-Token", v)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"tin tài khoản\"}")).andReturn(), 201);
        assertThat(jdbc.queryForObject("SELECT patient_user_id FROM support_conversations WHERE id = ?", Long.class,
                visitorConvId)).isNull();

        // "Thiết bị khác": đăng nhập lại lấy JWT mới, không có mã vãng lai
        JsonNode login = body(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", email, "password", "Qa@12345")))).andReturn(), 200);
        String jwt2 = login.get("accessToken").asText();
        JsonNode mine = body(mvc.perform(auth(get("/api/public/support/conversation"), jwt2)).andReturn(), 200);
        assertThat(bodies(mine.get("messages"))).containsExactly("tin tài khoản");
        body(mvc.perform(auth(post("/api/public/support/messages"), jwt2).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"tin máy khác\"}")).andReturn(), 201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations WHERE patient_user_id = ?",
                Integer.class, pid)).isEqualTo(1);
        long patientConvId = jdbc.queryForObject("SELECT id FROM support_conversations WHERE patient_user_id = ?",
                Long.class, pid);

        JsonNode list = body(mvc.perform(auth(get("/api/support/conversations?size=100"), admin)).andReturn(), 200);
        JsonNode pRow = byId(list.get("content"), patientConvId);
        JsonNode vRow = byId(list.get("content"), visitorConvId);
        assertThat(pRow.get("customerKind").asText()).isEqualTo("PATIENT");
        assertThat(pRow.get("customerName").asText()).isEqualTo("QA Bệnh Nhân Chat");
        assertThat(vRow.get("customerKind").asText()).isEqualTo("VISITOR");
        assertThat(vRow.get("customerName").isNull()).isTrue();

        JsonNode detail = body(mvc.perform(auth(get("/api/support/conversations/" + patientConvId), supportA))
                .andReturn(), 200);
        assertThat(detail.get("customer").get("fullName").asText()).isEqualTo("QA Bệnh Nhân Chat");
        assertThat(detail.get("customer").get("email").asText()).isEqualTo(email);
        assertThat(detail.get("customer").get("phone").asText()).isNotBlank();
        JsonNode vDetail = body(mvc.perform(auth(get("/api/support/conversations/" + visitorConvId), supportA))
                .andReturn(), 200);
        assertThat(vDetail.get("customer").get("kind").asText()).isEqualTo("VISITOR");
        assertThat(vDetail.get("customer").get("fullName").isNull()).isTrue();
        assertThat(vDetail.get("customer").get("phone").isNull()).isTrue();
        assertThat(vDetail.get("customer").get("email").isNull()).isTrue();
    }

    /** TC-26 (AC-12): mọi JWT không phải PATIENT bị 403 SUPPORT_CUSTOMER_ONLY ở cả 4 endpoint khách, kể cả kèm mã vãng lai. */
    @Test
    void nonPatientRolesForbiddenOnCustomerEndpoints() throws Exception {
        long before = jdbc.queryForObject("SELECT count(*) FROM support_conversations", Long.class);
        String pharmacist = jwt.issue(user("ph", RoleCode.PHARMACIST));
        String receptionist = jwt.issue(user("rc", RoleCode.RECEPTIONIST));
        for (String t : List.of(doctor, pharmacist, receptionist, supportA, admin)) {
            List<MockHttpServletRequestBuilder> calls = List.of(
                    post("/api/public/support/messages").contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}"),
                    get("/api/public/support/conversation"),
                    post("/api/public/support/read"),
                    get("/api/public/support/stream").accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON));
            for (MockHttpServletRequestBuilder c : calls) {
                MvcResult r = mvc.perform(auth(c, t).header("X-Visitor-Token", visitor())).andReturn();
                assertThat(r.getResponse().getStatus()).as(r.getRequest().getRequestURI()).isEqualTo(403);
                assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("SUPPORT_CUSTOMER_ONLY");
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations", Long.class)).isEqualTo(before);
    }

    /** TC-28, TC-30 (AC-13): mã khác không đọc/đánh dấu đọc được hội thoại của người khác; ?id= bị bỏ qua; JWT hết hạn → 401. */
    @Test
    void ownershipAndExpiredJwt() throws Exception {
        String a = visitor();
        String ipA = nextIp();
        send(a, ipA, "bí mật A", 201);
        long convA = visitorConv(a);
        staffSend(convA, supportA, "trả lời A", 201);

        String b = visitor();
        String ipB = nextIp();
        JsonNode other = customerThread(b, ipB, "?id=" + convA);
        assertThat(other.get("conversation").isNull()).isTrue();
        assertThat(status(withIp(post("/api/public/support/read").header("X-Visitor-Token", b), ipB))).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT customer_unread FROM support_conversations WHERE id = ?",
                Integer.class, convA)).isEqualTo(1);
        send(b, ipB, "tin B", 201);
        assertThat(bodies(customerThread(b, ipB, "").get("messages"))).containsExactly("tin B");
        assertThat(visitorConv(b)).isNotEqualTo(convA);

        // P2 không thấy hội thoại của P
        patientConversation("tin của P");
        String p2 = jwt.issue(user("p2", RoleCode.PATIENT));
        assertThat(body(mvc.perform(auth(get("/api/public/support/conversation"), p2)).andReturn(), 200)
                .get("conversation").isNull()).isTrue();

        // JWT hết hạn (ký đúng khoá, ttl âm) → 401, không thành khách vãng lai
        JwtService expiredIssuer = new JwtService(new vn.medischedule.common.config.AppProperties(
                new vn.medischedule.common.config.AppProperties.Jwt(secret(), -5), null, null, null, null));
        String expired = expiredIssuer.issue(patientUser);
        long before = jdbc.queryForObject("SELECT count(*) FROM support_conversations", Long.class);
        MvcResult r = mvc.perform(withIp(auth(post("/api/public/support/messages"), expired).header("X-Visitor-Token", visitor())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}"), nextIp())).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations", Long.class)).isEqualTo(before);
    }

    /** TC-29, TC-61, TC-62 (AC-13, 24): 8 endpoint nhân viên — 401 không token, 403 với bác sĩ/dược sĩ/lễ tân/bệnh nhân. */
    @Test
    void staffEndpointsForbiddenForOtherRoles() throws Exception {
        long convId = patientConversation("cần hỗ trợ");
        Map<String, Object> snapshot = jdbc.queryForMap("SELECT status, assignee_id, staff_unread, customer_unread "
                + "FROM support_conversations WHERE id = ?", convId);
        String pharmacist = jwt.issue(user("ph", RoleCode.PHARMACIST));
        String receptionist = jwt.issue(user("rc", RoleCode.RECEPTIONIST));
        String base = "/api/support/conversations/" + convId;
        List<java.util.function.Supplier<MockHttpServletRequestBuilder>> calls = List.of(
                () -> get("/api/support/conversations"),
                () -> get(base),
                () -> get(base + "/messages"),
                () -> post(base + "/messages").contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}"),
                () -> post(base + "/read"),
                () -> post(base + "/close"),
                () -> get("/api/support/unread-count"),
                () -> get("/api/support/stream").accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON));
        for (var c : calls) {
            assertThat(status(c.get())).isEqualTo(401);
            for (String t : List.of(doctor, pharmacist, receptionist, patient)) {
                assertThat(status(auth(c.get(), t))).isEqualTo(403);
            }
        }
        assertThat(jdbc.queryForMap("SELECT status, assignee_id, staff_unread, customer_unread "
                + "FROM support_conversations WHERE id = ?", convId)).isEqualTo(snapshot);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_messages WHERE conversation_id = ? "
                + "AND sender_type = 'STAFF'", Integer.class, convId)).isZero();
    }

    /** TC-32, TC-78, TC-80 (AC-14 + hồi quy): SUPPORT chỉ vào /api/support; quyền cũ của ADMIN/lễ tân không đổi; ASYNC permitAll không mở REQUEST. */
    @Test
    void supportRoleScopeAndOldPermissionsUnchanged() throws Exception {
        String receptionist = jwt.issue(user("rc", RoleCode.RECEPTIONIST));
        assertThat(status(auth(get("/api/admin/users"), supportA))).isEqualTo(403);
        assertThat(status(auth(get("/api/reception/appointments"), supportA))).isEqualTo(403);
        assertThat(status(auth(get("/api/support/conversations"), supportA))).isEqualTo(200);
        assertThat(status(auth(get("/api/admin/users"), receptionist))).isEqualTo(403);
        assertThat(status(auth(get("/api/reception/appointments"), receptionist))).isNotIn(401, 403);
        assertThat(status(auth(get("/api/admin/users"), admin))).isEqualTo(200);
        assertThat(status(get("/api/auth/me"))).isEqualTo(401);
        assertThat(status(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content("{}"))).isEqualTo(401);
    }

    /** TC-34, TC-35 (AC-15): sắp theo tin mới nhất, trường của dòng, lọc trạng thái / Của tôi, phân trang. */
    @Test
    void staffListOrderFieldsAndFilters() throws Exception {
        String v1 = visitor(), v2 = visitor(), v3 = visitor(), v4 = visitor();
        String ip = nextIp(), ip2 = nextIp();
        send(v1, ip, "v1 lần 1", 201);
        long c1 = visitorConv(v1);
        long cp = patientConversation("bệnh nhân hỏi");
        send(v2, ip, "v2 hỏi", 201);
        long c2 = visitorConv(v2);
        send(v1, ip, "v1 lần 2 " + "x".repeat(300), 201);

        JsonNode list = body(mvc.perform(auth(get("/api/support/conversations?size=100"), supportA)).andReturn(), 200);
        List<Long> order = new ArrayList<>();
        for (JsonNode r : list.get("content")) {
            long id = r.get("id").asLong();
            if (id == c1 || id == c2 || id == cp) order.add(id);
        }
        assertThat(order).containsExactly(c1, c2, cp);
        JsonNode r1 = byId(list.get("content"), c1);
        assertThat(r1.get("lastMessagePreview").asText()).hasSize(200).startsWith("v1 lần 2 ");
        assertThat(r1.get("staffUnread").asInt()).isEqualTo(2);
        assertThat(r1.get("lastMessageAt").isNull()).isFalse();
        assertThat(r1.get("assignee").isNull()).isTrue();
        assertThat(byId(list.get("content"), cp).get("customerName").asText()).isEqualTo("QA pt");

        // NEW (c2), OPEN của A (c1), OPEN của B (cp), CLOSED (c3)
        staffSend(c1, supportA, "A nhận", 201);
        staffSend(cp, supportB, "B nhận", 201);
        send(v3, ip2, "v3", 201);
        long c3 = visitorConv(v3);
        staffSend(c3, supportA, "xong", 201);
        body(mvc.perform(auth(post("/api/support/conversations/" + c3 + "/close"), supportA)).andReturn(), 200);
        send(v4, ip2, "v4", 201);

        assertThat(idsOf("", supportA)).contains(c1, c2, cp).doesNotContain(c3);
        assertThat(idsOf("?status=NEW", supportA)).contains(c2).doesNotContain(c1, cp, c3);
        assertThat(idsOf("?status=OPEN", supportA)).contains(c1, cp).doesNotContain(c2, c3);
        assertThat(idsOf("?status=CLOSED", supportA)).contains(c3).doesNotContain(c1, c2, cp);
        assertThat(idsOf("?mine=true", supportA)).containsExactlyInAnyOrder(c1);
        assertThat(idsOf("?status=OPEN&mine=true", supportB)).containsExactly(cp);
        assertThat(idsOf("?status=CLOSED&mine=true", supportA)).containsExactly(c3);
        assertThat(byId(body(mvc.perform(auth(get("/api/support/conversations?status=OPEN&size=100"), supportB))
                .andReturn(), 200).get("content"), c1).get("assignee").get("fullName").asText()).isEqualTo("QA sa");

        JsonNode page0 = body(mvc.perform(auth(get("/api/support/conversations?size=1&page=0"), supportA)).andReturn(), 200);
        assertThat(page0.get("content")).hasSize(1);
        assertThat(page0.get("page").get("totalElements").asLong()).isGreaterThanOrEqualTo(4);
    }

    /** TC-37, TC-39, TC-50, TC-53 (AC-16, 20, 21): chi tiết, đọc cho cả đội, đếm hội thoại chưa đọc, id lạ → 404. */
    @Test
    void detailReadUnreadCountAnd404() throws Exception {
        String v1 = visitor(), v2 = visitor();
        String ip = nextIp();
        send(v1, ip, "a1", 201);
        send(v1, ip, "a2", 201);
        send(v2, ip, "b1", 201);
        long c1 = visitorConv(v1), c2 = visitorConv(v2);
        long base = unreadCount() - 2;

        JsonNode msgs = body(mvc.perform(auth(get("/api/support/conversations/" + c1 + "/messages"), supportA))
                .andReturn(), 200);
        assertThat(bodies(msgs.get("messages"))).containsExactly("a1", "a2");
        assertThat(status(auth(post("/api/support/conversations/" + c1 + "/read"), supportA))).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT staff_unread FROM support_conversations WHERE id = ?", Integer.class, c1))
                .isZero();
        // D5: một người đọc là cả đội đã đọc
        assertThat(byId(body(mvc.perform(auth(get("/api/support/conversations?size=100"), admin)).andReturn(), 200)
                .get("content"), c1).get("staffUnread").asInt()).isZero();
        assertThat(unreadCount()).isEqualTo(base + 1);
        assertThat(byId(body(mvc.perform(auth(get("/api/support/conversations?size=100"), admin)).andReturn(), 200)
                .get("content"), c2).get("staffUnread").asInt()).isEqualTo(1);

        String missing = "/api/support/conversations/999999999";
        for (MockHttpServletRequestBuilder c : List.of(get(missing), get(missing + "/messages"), post(missing + "/read"),
                post(missing + "/close"), post(missing + "/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"x\"}"))) {
            MvcResult r = mvc.perform(auth(c, supportA)).andReturn();
            assertThat(r.getResponse().getStatus()).isEqualTo(404);
            assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .contains("SUPPORT_CONVERSATION_NOT_FOUND");
        }
    }

    /** TC-41, TC-45, TC-47 (AC-17, 19): nhận phụ trách, người khác trả lời không đổi assignee, khách không thấy tên. */
    @Test
    void firstReplyClaimsOthersKeepAssignee() throws Exception {
        String v = visitor();
        String ip = nextIp();
        send(v, ip, "hỏi", 201);
        long id = visitorConv(v);
        staffSend(id, supportA, "A trả lời", 201);
        JsonNode d = body(mvc.perform(auth(get("/api/support/conversations/" + id), supportB)).andReturn(), 200)
                .get("conversation");
        assertThat(d.get("status").asText()).isEqualTo("OPEN");
        assertThat(d.get("assignee").get("id").asLong()).isEqualTo(supportAId);
        assertThat(d.get("assignee").get("fullName").asText()).isEqualTo("QA sa");
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM support_conversations WHERE id = ?", id);
        assertThat(((Number) row.get("customer_unread")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("staff_unread")).intValue()).isZero();

        staffSend(id, supportB, "B bổ sung", 201);
        assertThat(jdbc.queryForObject("SELECT assignee_id FROM support_conversations WHERE id = ?", Long.class, id))
                .isEqualTo(supportAId);
        JsonNode staffView = body(mvc.perform(auth(get("/api/support/conversations/" + id + "/messages"), admin))
                .andReturn(), 200).get("messages");
        assertThat(staffView.get(1).get("staffName").asText()).isEqualTo("QA sa");
        assertThat(staffView.get(2).get("staffName").asText()).isEqualTo("QA sb");
        for (JsonNode m : customerThread(v, ip, "").get("messages")) {
            assertThat(m.has("staffId")).isFalse();
            assertThat(m.has("staffName")).isFalse();
        }

        // Nhân viên trả lời hội thoại đã đóng → OPEN, giữ người phụ trách
        body(mvc.perform(auth(post("/api/support/conversations/" + id + "/close"), supportA)).andReturn(), 200);
        staffSend(id, supportB, "nhắn thêm sau khi đóng", 201);
        Map<String, Object> after = jdbc.queryForMap("SELECT status, assignee_id FROM support_conversations WHERE id = ?", id);
        assertThat(after.get("status")).isEqualTo("OPEN");
        assertThat(((Number) after.get("assignee_id")).longValue()).isEqualTo(supportAId);
    }

    /** TC-43 (AC-18): lặp 10 vòng tranh nhận, mỗi vòng một hội thoại mới. */
    @Test
    void concurrentFirstRepliesRepeated() throws Exception {
        for (int round = 0; round < 10; round++) {
            String v = visitor();
            send(v, nextIp(), "vòng " + round, 201);
            long id = visitorConv(v);
            List<Future<Integer>> rs = parallel(List.of(
                    () -> status(auth(post("/api/support/conversations/" + id + "/messages"), supportA)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"A\"}")),
                    () -> status(auth(post("/api/support/conversations/" + id + "/messages"), supportB)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"B\"}"))));
            for (Future<Integer> f : rs) {
                assertThat(f.get()).isEqualTo(201);
            }
            Map<String, Object> c = jdbc.queryForMap("SELECT * FROM support_conversations WHERE id = ?", id);
            List<Long> senders = jdbc.queryForList("SELECT staff_user_id FROM support_messages WHERE conversation_id = ? "
                    + "AND sender_type = 'STAFF' ORDER BY id", Long.class, id);
            assertThat(senders).as("vòng " + round).containsExactlyInAnyOrder(supportAId, supportBId);
            assertThat(((Number) c.get("assignee_id")).longValue()).as("vòng " + round).isEqualTo(senders.get(0));
            assertThat(c.get("status")).isEqualTo("OPEN");
            assertThat(((Number) c.get("customer_unread")).intValue()).isEqualTo(2);
        }
    }

    /** TC-54 (AC-22): đóng giữ người phụ trách, rời bộ lọc mặc định. */
    @Test
    void closeKeepsAssigneeAndLeavesDefaultFilter() throws Exception {
        String v = visitor();
        send(v, nextIp(), "hỏi", 201);
        long id = visitorConv(v);
        staffSend(id, supportB, "trả lời", 201);
        JsonNode s = body(mvc.perform(auth(post("/api/support/conversations/" + id + "/close"), supportA)).andReturn(), 200);
        assertThat(s.get("status").asText()).isEqualTo("CLOSED");
        assertThat(s.get("assignee").get("id").asLong()).isEqualTo(supportBId);
        assertThat(idsOf("", supportA)).doesNotContain(id);
        assertThat(idsOf("?status=CLOSED", supportA)).contains(id);
    }

    /** TC-63, TC-64, TC-81 (AC-25 + hồi quy): dòng vai trò, ADMIN tạo/đổi vai trò CSKH, tạo nhân viên vai trò cũ. */
    @Test
    void supportRoleSeededAndManagedByAdmin() throws Exception {
        Map<String, Object> role = jdbc.queryForMap("SELECT id, code, name FROM roles WHERE code = 'SUPPORT'");
        assertThat(((Number) role.get("id")).longValue()).isEqualTo(6L);
        assertThat(role.get("name")).isEqualTo("CSKH");

        String email = "qa_sc_new_" + run + "@example.com";
        JsonNode created = body(mvc.perform(auth(post("/api/admin/users"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "Qa@12345",
                        "fullName", "QA CSKH Mới", "role", "SUPPORT")))).andReturn(), 201);
        long id = created.get("id").asLong();
        userIds.add(id);
        assertThat(created.get("role").asText()).isEqualTo("SUPPORT");

        String token = body(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", email, "password", "Qa@12345")))).andReturn(), 200)
                .get("accessToken").asText();
        assertThat(body(mvc.perform(auth(get("/api/auth/me"), token)).andReturn(), 200).get("role").asText())
                .isEqualTo("SUPPORT");
        assertThat(status(auth(get("/api/support/unread-count"), token))).isEqualTo(200);

        JsonNode staffList = body(mvc.perform(auth(get("/api/admin/users?group=staff&q=qa_sc_new_" + run), admin))
                .andReturn(), 200);
        assertThat(staffList.get("content").get(0).get("role").asText()).isEqualTo("SUPPORT");

        assertThat(body(mvc.perform(auth(patch("/api/admin/users/" + id + "/role"), admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"RECEPTIONIST\"}")).andReturn(), 200).get("role").asText()).isEqualTo("RECEPTIONIST");
        assertThat(body(mvc.perform(auth(patch("/api/admin/users/" + id + "/role"), admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"SUPPORT\"}")).andReturn(), 200).get("role").asText()).isEqualTo("SUPPORT");
        assertThat(status(auth(patch("/api/admin/users/" + patientId + "/role"), admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"SUPPORT\"}"))).isEqualTo(400);

        JsonNode doc = body(mvc.perform(auth(post("/api/admin/users"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", "qa_sc_doc_" + run + "@example.com", "password", "Qa@12345",
                        "fullName", "QA Bác sĩ", "role", "DOCTOR")))).andReturn(), 201);
        userIds.add(doc.get("id").asLong());
        assertThat(doc.get("role").asText()).isEqualTo("DOCTOR");
    }

    /** TC-66 (AC-26): ADMIN làm trọn luồng như CSKH và được gán phụ trách khi trả lời đầu tiên. */
    @Test
    void adminWorksAsSupport() throws Exception {
        String v = visitor();
        send(v, nextIp(), "hỏi admin", 201);
        long id = visitorConv(v);
        assertThat(idsOf("", admin)).contains(id);
        assertThat(status(auth(get("/api/support/conversations/" + id), admin))).isEqualTo(200);
        assertThat(status(auth(post("/api/support/conversations/" + id + "/read"), admin))).isEqualTo(204);
        JsonNode m = body(mvc.perform(auth(post("/api/support/conversations/" + id + "/messages"), admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"admin trả lời\"}")).andReturn(), 201);
        assertThat(m.get("staffName").asText()).isEqualTo("QA ad");
        Long adminId = m.get("staffId").asLong();
        assertThat(jdbc.queryForObject("SELECT assignee_id FROM support_conversations WHERE id = ?", Long.class, id))
                .isEqualTo(adminId);
        assertThat(body(mvc.perform(auth(post("/api/support/conversations/" + id + "/close"), admin)).andReturn(), 200)
                .get("status").asText()).isEqualTo("CLOSED");
    }

    /** TC-68 (AC-27): người phụ trách bị khoá vẫn hiện tên; người khác trả lời được, phụ trách không đổi. */
    @Test
    void disabledAssigneeStillShownOthersCanReply() throws Exception {
        String v = visitor();
        send(v, nextIp(), "hỏi", 201);
        long id = visitorConv(v);
        staffSend(id, supportA, "A nhận", 201);
        assertThat(status(auth(patch("/api/admin/users/" + supportAId + "/enabled?value=false"), admin))).isEqualTo(200);

        JsonNode d = body(mvc.perform(auth(get("/api/support/conversations/" + id), supportB)).andReturn(), 200)
                .get("conversation");
        assertThat(d.get("assignee").get("fullName").asText()).isEqualTo("QA sa");
        assertThat(byId(body(mvc.perform(auth(get("/api/support/conversations?size=100"), supportB)).andReturn(), 200)
                .get("content"), id).get("assignee").get("fullName").asText()).isEqualTo("QA sa");
        staffSend(id, supportB, "B tiếp", 201);
        JsonNode msgs = body(mvc.perform(auth(get("/api/support/conversations/" + id + "/messages"), supportB))
                .andReturn(), 200).get("messages");
        assertThat(msgs.get(1).get("staffName").asText()).isEqualTo("QA sa");
        assertThat(jdbc.queryForObject("SELECT assignee_id FROM support_conversations WHERE id = ?", Long.class, id))
                .isEqualTo(supportAId);
    }

    /** TC-71 (GĐ-09, R6): một IP tạo tối đa N hội thoại vãng lai mới; IP khác độc lập; mã đã có hội thoại gửi tiếp được. */
    @Test
    void newVisitorConversationsLimitedPerIp() throws Exception {
        int limit = props.support().newConversationsPerIp();
        String ip = nextIp();
        String first = null;
        for (int i = 0; i < limit; i++) {
            String v = visitor();
            if (first == null) first = v;
            send(v, ip, "mới " + i, 201);
        }
        String over = visitor();
        MvcResult r = mvc.perform(withIp(post("/api/public/support/messages").header("X-Visitor-Token", over)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"quá\"}"), ip)).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(429);
        assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("RATE_LIMITED");
        assertThat(customerThread(over, nextIp(), "").get("conversation").isNull()).isTrue();
        send(over, nextIp(), "IP khác", 201);
        send(first, ip, "mã cũ gửi tiếp", 201);
    }

    /** TC-73 (R4 + TL item 2): cùng mã vãng lai chưa có hội thoại gửi 4 tin song song → 1 hội thoại, đếm đúng. */
    @Test
    void parallelFirstVisitorMessagesCreateOneConversation() throws Exception {
        String v = visitor();
        String ip = nextIp();
        List<java.util.concurrent.Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String b = "{\"body\":\"song song " + i + "\"}";
            tasks.add(() -> mvc.perform(withIp(post("/api/public/support/messages").header("X-Visitor-Token", v)
                    .contentType(MediaType.APPLICATION_JSON).content(b), ip)).andReturn().getResponse().getStatus());
        }
        for (Future<Integer> f : parallel(tasks)) {
            assertThat(f.get()).isEqualTo(201);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM support_conversations WHERE visitor_token_hash = "
                + "encode(sha256(convert_to(lower(?), 'UTF8')), 'hex')", Integer.class, v)).isEqualTo(1);
        long id = visitorConv(v);
        Map<String, Object> c = jdbc.queryForMap("SELECT * FROM support_conversations WHERE id = ?", id);
        assertThat(((Number) c.get("staff_unread")).intValue()).isEqualTo(4);
        String lastBody = jdbc.queryForObject("SELECT body FROM support_messages WHERE conversation_id = ? "
                + "ORDER BY id DESC LIMIT 1", String.class, id);
        assertThat(c.get("last_message_preview")).isEqualTo(lastBody);
    }

    /** TC-74 (TL item 2): khách và hai nhân viên gửi song song → bộ đếm nhất quán. */
    @Test
    void mixedConcurrentSendsKeepCountersConsistent() throws Exception {
        long id = patientConversation("mở đầu");
        staffSend(id, supportA, "nhận", 201);
        jdbc.update("UPDATE support_conversations SET customer_unread = 0 WHERE id = ?", id);
        long lastBefore = jdbc.queryForObject("SELECT max(id) FROM support_messages WHERE conversation_id = ?", Long.class, id);
        List<java.util.concurrent.Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            String b = "{\"body\":\"khách " + i + "\"}";
            tasks.add(() -> status(auth(post("/api/public/support/messages"), patient)
                    .contentType(MediaType.APPLICATION_JSON).content(b)));
        }
        for (String t : List.of(supportA, supportA, supportB, supportB)) {
            tasks.add(() -> status(auth(post("/api/support/conversations/" + id + "/messages"), t)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"nv\"}")));
        }
        for (Future<Integer> f : parallel(tasks)) {
            assertThat(f.get()).isEqualTo(201);
        }
        List<Map<String, Object>> msgs = jdbc.queryForList("SELECT id, sender_type FROM support_messages "
                + "WHERE conversation_id = ? AND id > ? ORDER BY id", id, lastBefore);
        assertThat(msgs).hasSize(9);
        int lastStaff = -1;
        for (int i = 0; i < msgs.size(); i++) {
            if ("STAFF".equals(msgs.get(i).get("sender_type"))) lastStaff = i;
        }
        int expectedStaffUnread = msgs.size() - 1 - lastStaff;
        Map<String, Object> c = jdbc.queryForMap("SELECT * FROM support_conversations WHERE id = ?", id);
        assertThat(((Number) c.get("customer_unread")).intValue()).isEqualTo(4);
        assertThat(((Number) c.get("staff_unread")).intValue()).isEqualTo(expectedStaffUnread);
    }

    /** TC-75: ràng buộc schema V36. */
    @Test
    void schemaConstraintsRejectInvalidRows() throws Exception {
        String hash = "f".repeat(64);
        List<String> bad = List.of(
                "INSERT INTO support_conversations (patient_user_id, visitor_token_hash) VALUES (" + patientId + ", '" + hash + "')",
                "INSERT INTO support_conversations (patient_user_id, visitor_token_hash) VALUES (NULL, NULL)",
                "INSERT INTO support_conversations (visitor_token_hash, status) VALUES ('" + "e".repeat(64) + "', 'FOO')");
        for (String sql : bad) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(sql))
                    .as(sql).isInstanceOf(org.springframework.dao.DataAccessException.class);
        }
        long id = patientConversation("ràng buộc");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO support_conversations (patient_user_id) VALUES (?)", patientId))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        for (String sql : List.of(
                "INSERT INTO support_messages (conversation_id, sender_type, body) VALUES (" + id + ", 'STAFF', 'x')",
                "INSERT INTO support_messages (conversation_id, sender_type, staff_user_id, body) VALUES (" + id
                        + ", 'CUSTOMER', " + supportAId + ", 'x')",
                "INSERT INTO support_messages (conversation_id, sender_type, body) VALUES (" + id + ", 'CUSTOMER', '   ')")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(sql))
                    .as(sql).isInstanceOf(org.springframework.dao.DataAccessException.class);
        }
    }

    // ---------- tiện ích QA ----------

    @Autowired vn.medischedule.common.config.AppProperties props;

    private String nextIp() {
        int n = IP.getAndIncrement();
        return "10.78." + (n / 250) + "." + (n % 250 + 1);
    }

    private MockHttpServletRequestBuilder withIp(MockHttpServletRequestBuilder b, String ip) {
        return b.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
    }

    private void send(String visitorToken, String ip, String text, int expected) throws Exception {
        body(mvc.perform(withIp(post("/api/public/support/messages").header("X-Visitor-Token", visitorToken)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("body", text))), ip))
                .andReturn(), expected);
    }

    private void staffSend(long convId, String token, String text, int expected) throws Exception {
        body(mvc.perform(auth(post("/api/support/conversations/" + convId + "/messages"), token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("body", text))))
                .andReturn(), expected);
    }

    private JsonNode customerThread(String visitorToken, String ip, String query) throws Exception {
        return body(mvc.perform(withIp(get("/api/public/support/conversation" + query)
                .header("X-Visitor-Token", visitorToken), ip)).andReturn(), 200);
    }

    private long visitorConv(String visitorToken) {
        return jdbc.queryForObject("SELECT id FROM support_conversations WHERE visitor_token_hash = "
                + "encode(sha256(convert_to(lower(?), 'UTF8')), 'hex')", Long.class, visitorToken);
    }

    private long unreadCount() throws Exception {
        return body(mvc.perform(auth(get("/api/support/unread-count"), supportA)).andReturn(), 200)
                .get("conversations").asLong();
    }

    private List<Long> idsOf(String query, String token) throws Exception {
        String sep = query.isEmpty() ? "?" : "&";
        JsonNode page = body(mvc.perform(auth(get("/api/support/conversations" + query + sep + "size=100"), token))
                .andReturn(), 200);
        List<Long> out = new ArrayList<>();
        page.get("content").forEach(r -> out.add(r.get("id").asLong()));
        return out;
    }

    private static List<String> bodies(JsonNode messages) {
        List<String> out = new ArrayList<>();
        messages.forEach(m -> out.add(m.get("body").asText()));
        return out;
    }

    private static JsonNode byId(JsonNode rows, long id) {
        for (JsonNode r : rows) {
            if (r.get("id").asLong() == id) return r;
        }
        throw new AssertionError("Không thấy hội thoại " + id);
    }

    private String phone() {
        return "09" + String.format("%08d", Math.floorMod(System.nanoTime(), 100_000_000L));
    }

    private String secret() {
        return props.jwt().secret();
    }

    private static MockHttpServletRequestBuilder patch(String url) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(url);
    }

    // ---------- tiện ích ----------

    private long patientConversation(String first) throws Exception {
        body(mvc.perform(auth(post("/api/public/support/messages"), patient).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("body", first)))).andReturn(), 201);
        return jdbc.queryForObject("SELECT id FROM support_conversations WHERE patient_user_id = ?", Long.class,
                patientId);
    }

    private User user(String tag, String role) {
        User u = auth.createUser("qa_sc_" + tag + "_" + run + "@example.com", null, "Qa@12345", "QA " + tag, null, role);
        userIds.add(u.getId());
        return u;
    }

    private Long[] ids() {
        return userIds.toArray(Long[]::new);
    }

    private String visitor() {
        String t = UUID.randomUUID().toString();
        visitorTokens.add(t);
        return t;
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token);
    }

    /** Mỗi khách vãng lai một IP riêng để không đụng giới hạn tạo hội thoại theo IP của các test khác. */
    private MockHttpServletRequestBuilder visitorReq(MockHttpServletRequestBuilder b, String token) {
        int n = IP.getAndIncrement();
        return b.header("X-Visitor-Token", token).with(r -> {
            r.setRemoteAddr("10.77." + (n / 250) + "." + (n % 250 + 1));
            return r;
        });
    }

    private int status(MockHttpServletRequestBuilder b) throws Exception {
        return mvc.perform(b).andReturn().getResponse().getStatus();
    }

    private JsonNode body(MvcResult r, int expected) throws Exception {
        String s = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.getResponse().getStatus()).as(s).isEqualTo(expected);
        return json.readTree(s);
    }

    private static JsonNode find(JsonNode rows, JsonNode sent) {
        for (JsonNode row : rows) {
            if (sent.get("body").asText().equals(row.get("lastMessagePreview").asText())) {
                return row;
            }
        }
        throw new AssertionError("Không thấy hội thoại trong danh sách");
    }

    private <T> List<Future<T>> parallel(List<java.util.concurrent.Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> out = new ArrayList<>();
            for (var t : tasks) {
                out.add(pool.submit(() -> {
                    go.await();
                    return t.call();
                }));
            }
            go.countDown();
            for (Future<T> f : out) {
                f.get();
            }
            return out;
        } finally {
            pool.shutdown();
        }
    }
}
