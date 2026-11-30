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
