package vn.medischedule.emr;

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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Tích hợp "Nhắc tái khám" trên DB qa_* (TL Action Item 6): điều kiện read-model (AC-08/09/10), gửi nhắc và bỏ qua
 * (AC-19/20), hộp thư chỉ của chính tài khoản (AC-26), phân quyền (AC-03), migration V36/V37.
 * Dữ liệu test: tên chứa "QAFU", SĐT 09770034xx, mã lịch QAFU*, email qafu.*@example.com — dọn trước và sau mỗi test.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FollowUpReminderIntegrationTest {

    private static final String DEMO_PASSWORD = "demo@123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String PHONE_LIKE = "09770034__";
    private static final String EMAIL_A = "qafu.a@example.com";
    private static final String EMAIL_B = "qafu.b@example.com";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    final LocalDate today = LocalDate.now(ZONE);
    /** Ngày tái khám dùng chung, đủ xa để không lẫn dữ liệu mẫu (vẫn lọc thêm q=QAFU). */
    final LocalDate due = today.plusDays(200);
    long userA;
    long userB;
    int seq;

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
        cleanUp();
        userA = createPatientUser(EMAIL_A, "QAFU Chủ A", "0977003490");
        userB = createPatientUser(EMAIL_B, "QAFU Chủ B", "0977003491");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM notification WHERE user_id IN (SELECT id FROM users WHERE email LIKE 'qafu.%@example.com')");
        jdbc.update("DELETE FROM medical_record WHERE appointment_id IN (SELECT id FROM appointment WHERE booking_code LIKE 'QAFU%')");
        jdbc.update("DELETE FROM appointment WHERE booking_code LIKE 'QAFU%'");
        jdbc.update("UPDATE patient SET merged_into_id = NULL WHERE phone LIKE ?", PHONE_LIKE);
        jdbc.update("DELETE FROM patient WHERE phone LIKE ?", PHONE_LIKE);
        jdbc.update("DELETE FROM users WHERE email LIKE 'qafu.%@example.com'");
    }

    @Test
    void migrationsAddInAppColumnsAndMockData() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'notification' "
                + "AND column_name IN ('type', 'ref_id', 'payload', 'read_at', 'created_by_user_id')", Long.class))
                .isEqualTo(5L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE indexname IN "
                + "('idx_notification_inbox', 'idx_notification_ref', 'idx_medical_record_follow_up')", Long.class))
                .isEqualTo(3L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booking_code LIKE 'MOCKFU%'", Long.class))
                .isGreaterThanOrEqualTo(1L);
    }

    @Test
    void wrongRoleOrAnonymousRejectedAndNothingCreated() throws Exception {
        long before = count("SELECT count(*) FROM notification");
        String query = "/api/reception/follow-ups?from=" + today + "&to=" + today.plusDays(7);
        Map<String, Object> body = Map.of("filter", Map.of("from", today.toString(), "to", today.plusDays(7).toString()),
                "includeReminded", true);
        for (String login : List.of("bacsi", "duocsi", "benhnhan")) {
            String token = bearer(login);
            assertThat(send(get(query), token, null).getStatus()).as(login).isEqualTo(403);
            assertThat(send(post("/api/reception/follow-ups/remind"), token, body).getStatus()).as(login).isEqualTo(403);
        }
        assertThat(send(get(query), null, null).getStatus()).isEqualTo(401);
        assertThat(send(post("/api/reception/follow-ups/remind"), null, body).getStatus()).isEqualTo(401);
        assertThat(send(get("/api/patient/notifications"), bearer("letan"), null).getStatus()).isEqualTo(403);
        assertThat(count("SELECT count(*) FROM notification")).isEqualTo(before);
    }

    @Test
    void listAppliesEligibilityRules() throws Exception {
        long p1 = patient("QAFU Bình", userA);
        visitWithRecord(p1, today.minusDays(10), due, true);                     // hiện
        long p2 = patient("QAFU An Không TK", null);
        visitWithRecord(p2, today.minusDays(9), due.plusDays(1), true);          // hiện, không tài khoản
        long p3 = patient("QAFU Cũ Có Hẹn", null);                               // AC-08
        visitWithRecord(p3, today.minusDays(40), due, true);
        visitWithRecord(p3, today.minusDays(5), null, true);
        long p4 = patient("QAFU Đã Đặt", null);                                  // AC-09: đặt lịch sau → ẩn
        visitWithRecord(p4, today.minusDays(20), due, true);
        appointment(p4, today.plusDays(3), "BOOKED");
        long p5 = patient("QAFU Huỷ Lịch", null);                                // AC-09: lịch sau đã huỷ → vẫn hiện
        visitWithRecord(p5, today.minusDays(20), due, true);
        appointment(p5, today.plusDays(3), "CANCELLED");
        long p6 = patient("QAFU Chưa Ký", null);                                 // AC-10
        visitWithRecord(p6, today.minusDays(8), due, false);
        long p7 = patient("QAFU Đã Gộp", null);                                  // AC-10
        visitWithRecord(p7, today.minusDays(8), due, true);
        jdbc.update("UPDATE patient SET merged_into_id = ? WHERE id = ?", p1, p7);
        long p8 = patient("QAFU Ngoài Khoảng", null);
        visitWithRecord(p8, today.minusDays(8), due.plusDays(30), true);

        JsonNode res = list(bearer("letan"), due.minusDays(1), due.plusDays(2), "qafu");
        List<String> names = names(res);
        // Sắp theo ngày tái khám, cùng ngày theo tên (AC-04)
        assertThat(names).containsExactly("QAFU Bình", "QAFU Huỷ Lịch", "QAFU An Không TK");
        assertThat(res.at("/page/page/totalElements").asLong()).isEqualTo(3);
        assertThat(res.get("withAccount").asLong()).isEqualTo(1);
        assertThat(res.get("remindedWithAccount").asLong()).isZero();
        JsonNode first = res.at("/page/content/0");
        assertThat(first.get("hasAccount").asBoolean()).isTrue();
        assertThat(first.get("accountEmail").asText()).isEqualTo(EMAIL_A);
        assertThat(first.get("followUpDate").asText()).isEqualTo(due.toString());
        assertThat(res.at("/page/content/2/hasAccount").asBoolean()).isFalse();

        // Tìm theo mã bệnh nhân và SĐT
        String code = jdbc.queryForObject("SELECT patient_code FROM patient WHERE id = ?", String.class, p1);
        assertThat(names(list(bearer("letan"), due.minusDays(1), due.plusDays(2), code.toLowerCase())))
                .containsExactly("QAFU Bình");

        // Khoảng ngày sai → 400
        var bad = send(get("/api/reception/follow-ups?from=" + due + "&to=" + due.minusDays(1)), bearer("letan"), null);
        assertThat(bad.getStatus()).isEqualTo(400);
        assertThat(json.readTree(body(bad)).get("code").asText()).isEqualTo("INVALID_RANGE");
    }

    @Test
    void remindSkipsIneligibleAndInboxIsPerAccount() throws Exception {
        long p1 = patient("QAFU Bình", userA);
        long r1 = visitWithRecord(p1, today.minusDays(10), due, true);
        long p2 = patient("QAFU An Không TK", null);
        long r2 = visitWithRecord(p2, today.minusDays(9), due, true);
        long p4 = patient("QAFU Đã Đặt", userB);
        long r4 = visitWithRecord(p4, today.minusDays(20), due, true);
        appointment(p4, today.plusDays(3), "BOOKED");                            // AC-20: không còn trong diện
        String staff = bearer("letan");

        JsonNode result = json.readTree(body(send(post("/api/reception/follow-ups/remind"), staff,
                Map.of("recordIds", List.of(r1, r2, r4), "includeReminded", false))));
        assertThat(result.get("sent").asInt()).isEqualTo(1);
        assertThat(result.get("skipped").asInt()).isEqualTo(2);

        JsonNode row = list(staff, due, due, "qafu bình").at("/page/content/0");
        assertThat(row.get("remindCount").asInt()).isEqualTo(1);
        assertThat(row.get("lastRemindedAt").asText()).endsWith("+07:00");

        // Gửi tất cả mặc định bỏ qua người đã nhắc
        JsonNode all = json.readTree(body(send(post("/api/reception/follow-ups/remind"), staff,
                Map.of("filter", Map.of("from", due.toString(), "to", due.toString(), "q", "qafu"),
                        "includeReminded", false))));
        assertThat(all.get("sent").asInt()).isZero();
        assertThat(all.get("skipped").asInt()).isEqualTo(1);

        // Chủ tài khoản A thấy thông báo, B không thấy và không đánh dấu được (AC-26)
        String a = bearer(EMAIL_A);
        String b = bearer(EMAIL_B);
        assertThat(unread(a)).isEqualTo(1);
        JsonNode inbox = json.readTree(body(send(get("/api/patient/notifications"), a, null)));
        JsonNode n = inbox.at("/content/0");
        long id = n.get("id").asLong();
        assertThat(n.get("type").asText()).isEqualTo("FOLLOW_UP");
        assertThat(n.get("read").asBoolean()).isFalse();
        assertThat(n.get("content").asText()).contains("QAFU Bình").contains("Vui lòng đặt lịch");
        assertThat(n.at("/payload/followUpDate").asText()).isEqualTo(due.toString());
        assertThat(n.at("/payload/patientId").asLong()).isEqualTo(p1);

        assertThat(json.readTree(body(send(get("/api/patient/notifications"), b, null))).get("content")).isEmpty();
        assertThat(send(post("/api/patient/notifications/read"), b, Map.of("ids", List.of(id))).getStatus())
                .isEqualTo(204);
        assertThat(unread(a)).isEqualTo(1);
        assertThat(send(post("/api/patient/notifications/read"), a, Map.of("ids", List.of(id))).getStatus())
                .isEqualTo(204);
        assertThat(unread(a)).isZero();

        // AC-19: bệnh án mới có hẹn mới → dòng mới, trạng thái nhắc reset
        long rNew = visitWithRecord(p1, today.minusDays(2), due.plusDays(1), true);
        JsonNode fresh = list(staff, due, due.plusDays(1), "qafu bình").at("/page/content/0");
        assertThat(fresh.get("recordId").asLong()).isEqualTo(rNew);
        assertThat(fresh.get("remindCount").asInt()).isZero();
    }

    // ---------- Bổ sung của QA (docs/tests/follow-up-reminder-test-cases.md) ----------

    /** TC-04, TC-09, TC-10, TC-14, TC-16, TC-17, TC-18: tie-break, biên khoảng, quá hạn, phân trang, rỗng, size. */
    @Test
    void listTieBreakBoundariesOverdueAndPaging() throws Exception {
        long an = patient("QAFU An", userB);
        visitWithRecord(an, today.minusDays(12), due, true);
        long bao = patient("QAFU Bảo", null);
        visitWithRecord(bao, today.minusDays(12), due.plusDays(1), true);
        long minh = patient("QAFU Minh", userA);                                 // hai bệnh án ký cùng ngày khám
        visitWithRecord(minh, today.minusDays(10), due.plusDays(5), true);
        long rMinh = visitWithRecord(minh, today.minusDays(10), due.plusDays(3), true);
        long late = patient("QAFU Quá Hạn", null);
        visitWithRecord(late, today.minusDays(30), today.minusDays(5), true);
        // Mật khẩu admin gốc lấy từ .env → tạo tài khoản ADMIN riêng cho test (dọn theo mẫu qafu.%@example.com)
        jdbc.update("""
                INSERT INTO users (email, password_hash, full_name, phone, role_id)
                SELECT 'qafu.admin@example.com', (SELECT password_hash FROM users WHERE username = 'benhnhan'),
                       'QAFU Admin', '0977003492', r.id FROM roles r WHERE r.code = 'ADMIN'
                """);
        String admin = bearer("qafu.admin@example.com");

        // TC-14: cùng visit_date → bệnh án id lớn hơn là gần nhất
        JsonNode all = list(admin, due, due.plusDays(5), "qafu");
        assertThat(names(all)).containsExactly("QAFU An", "QAFU Bảo", "QAFU Minh");
        assertThat(all.at("/page/content/2/recordId").asLong()).isEqualTo(rMinh);
        assertThat(all.at("/page/content/2/followUpDate").asText()).isEqualTo(due.plusDays(3).toString());

        // TC-09: tính cả hai đầu khoảng
        assertThat(names(list(admin, due, due, "qafu"))).containsExactly("QAFU An");
        assertThat(names(list(admin, due.plusDays(3), due.plusDays(3), "qafu"))).containsExactly("QAFU Minh");
        assertThat(names(list(admin, due.plusDays(4), due.plusDays(5), "qafu"))).isEmpty();

        // TC-10: quá hạn chỉ nằm trong khoảng quá khứ
        assertThat(names(list(admin, today.minusDays(30), today.minusDays(1), "qafu"))).containsExactly("QAFU Quá Hạn");
        assertThat(names(list(admin, today, today.plusDays(7), "qafu"))).doesNotContain("QAFU Quá Hạn");

        // TC-17: phân trang, số đếm trên toàn bộ kết quả lọc
        JsonNode p0 = page(admin, due, due.plusDays(5), 0, 2);
        assertThat(names(p0)).containsExactly("QAFU An", "QAFU Bảo");
        assertThat(p0.at("/page/page/totalElements").asLong()).isEqualTo(3);
        assertThat(p0.at("/page/page/totalPages").asLong()).isEqualTo(2);
        assertThat(p0.get("withAccount").asLong()).isEqualTo(2);
        JsonNode p1 = page(admin, due, due.plusDays(5), 1, 2);
        assertThat(names(p1)).containsExactly("QAFU Minh");
        assertThat(p1.get("withAccount").asLong()).isEqualTo(2);

        // TC-16: không ai khớp
        JsonNode empty = list(admin, due.plusDays(100), due.plusDays(101), "qafu");
        assertThat(empty.at("/page/content")).isEmpty();
        assertThat(empty.at("/page/page/totalElements").asLong()).isZero();
        assertThat(empty.get("withAccount").asLong()).isZero();

        // TC-18: size vượt 100 bị kẹp về 100; khoảng 367 ngày / thiếu ngày → 400 INVALID_RANGE
        assertThat(page(admin, due, due, 0, 101).at("/page/page/size").asInt()).isEqualTo(100);
        for (String q : List.of("from=" + today + "&to=" + today.plusDays(367), "from=" + today, "")) {
            var res = send(get("/api/reception/follow-ups?" + q), admin, null);
            assertThat(res.getStatus()).as(q).isEqualTo(400);
            assertThat(json.readTree(body(res)).get("code").asText()).as(q).isEqualTo("INVALID_RANGE");
        }
    }

    /** TC-24, TC-26, TC-27, TC-29, TC-30, TC-31, TC-33, TC-35: gửi lại, chọn ngoài khoảng, id lạ, mất liên kết. */
    @Test
    void remindResendOutsideRangeUnknownIdAndUnlinkedOwner() throws Exception {
        long pa = patient("QAFU An", userA);
        long ra = visitWithRecord(pa, today.minusDays(10), due.plusDays(1), true);
        long pb = patient("QAFU Bảo", userB);
        long rb = visitWithRecord(pb, today.minusDays(20), today.minusDays(5), true);   // quá hạn
        String staff = bearer("letan");
        long letanId = count("SELECT id FROM users WHERE username = 'letan'");

        // TC-29/31: chế độ chọn không xét khoảng ngày; id không tồn tại → skipped
        JsonNode r = remind(staff, Map.of("recordIds", List.of(ra, rb, 999_999_999L), "includeReminded", false));
        assertThat(r.get("sent").asInt()).isEqualTo(2);
        assertThat(r.get("skipped").asInt()).isEqualTo(1);

        // TC-24: bản ghi thông báo
        Map<String, Object> n = jdbc.queryForMap("SELECT * FROM notification WHERE type = 'FOLLOW_UP' AND ref_id = ?", ra);
        assertThat(n.get("channel")).isEqualTo("IN_APP");
        assertThat(n.get("status")).isEqualTo("SENT");
        assertThat(n.get("sent_at")).isNotNull();
        assertThat(n.get("read_at")).isNull();
        assertThat(((Number) n.get("user_id")).longValue()).isEqualTo(userA);
        assertThat(((Number) n.get("created_by_user_id")).longValue()).isEqualTo(letanId);
        assertThat(count("SELECT count(*) FROM notification WHERE type = 'FOLLOW_UP' AND ref_id = " + rb
                + " AND user_id = " + userB)).isEqualTo(1);

        // TC-26/27: gửi lại
        JsonNode skip = remind(staff, Map.of("recordIds", List.of(ra), "includeReminded", false));
        assertThat(skip.get("sent").asInt()).isZero();
        assertThat(skip.get("skipped").asInt()).isEqualTo(1);
        JsonNode again = remind(staff, Map.of("recordIds", List.of(ra), "includeReminded", true));
        assertThat(again.get("sent").asInt()).isEqualTo(1);
        assertThat(list(staff, due.plusDays(1), due.plusDays(1), "qafu an").at("/page/content/0/remindCount").asInt())
                .isEqualTo(2);

        // TC-33: gửi tất cả kèm người đã nhắc
        JsonNode all = remind(staff, Map.of("filter", Map.of("from", due.plusDays(1).toString(),
                "to", due.plusDays(1).toString(), "q", "qafu"), "includeReminded", true));
        assertThat(all.get("sent").asInt()).isEqualTo(1);

        // TC-30: hồ sơ mất liên kết tài khoản giữa lúc xem và lúc gửi
        jdbc.update("UPDATE patient SET owner_user_id = NULL WHERE id = ?", pb);
        JsonNode unlinked = remind(staff, Map.of("recordIds", List.of(rb), "includeReminded", true));
        assertThat(unlinked.get("sent").asInt()).isZero();
        assertThat(unlinked.get("skipped").asInt()).isEqualTo(1);

        // TC-35: request sai dạng → 400 INVALID_REQUEST, không tạo thông báo
        long before = count("SELECT count(*) FROM notification");
        for (Object body : List.of(Map.of("includeReminded", false),
                Map.of("recordIds", List.of(ra), "filter", Map.of("from", due.toString(), "to", due.toString()),
                        "includeReminded", false),
                Map.of("recordIds", List.of(), "includeReminded", false))) {
            var res = send(post("/api/reception/follow-ups/remind"), staff, body);
            assertThat(res.getStatus()).as(body.toString()).isEqualTo(400);
            assertThat(json.readTree(body(res)).get("code").asText()).isEqualTo("INVALID_REQUEST");
        }
        assertThat(count("SELECT count(*) FROM notification")).isEqualTo(before);
    }

    /** TC-06, TC-07, TC-39..TC-44: hộp thư mới nhất trước, đánh dấu đọc idempotent, validation, quyền. */
    @Test
    void inboxNewestFirstReadIsIdempotentAndValidated() throws Exception {
        long pa = patient("QAFU An", userA);
        long ra = visitWithRecord(pa, today.minusDays(10), due, true);
        String staff = bearer("letan");
        remind(staff, Map.of("recordIds", List.of(ra), "includeReminded", true));
        remind(staff, Map.of("recordIds", List.of(ra), "includeReminded", true));
        String a = bearer(EMAIL_A);
        String b = bearer(EMAIL_B);

        assertThat(unread(a)).isEqualTo(2);
        assertThat(unread(b)).isZero();
        JsonNode inbox = json.readTree(body(send(get("/api/patient/notifications"), a, null)));
        assertThat(inbox.get("content")).hasSize(2);
        long newest = inbox.at("/content/0/id").asLong();
        long older = inbox.at("/content/1/id").asLong();
        assertThat(newest).isGreaterThan(older);
        assertThat(inbox.at("/content/0/createdAt").asText()).endsWith("+07:00");

        assertThat(send(post("/api/patient/notifications/read"), a, Map.of("ids", List.of(older))).getStatus())
                .isEqualTo(204);
        assertThat(unread(a)).isEqualTo(1);
        Object readAt = jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", Object.class, older);
        assertThat(send(post("/api/patient/notifications/read"), a, Map.of("ids", List.of(older, older))).getStatus())
                .isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", Object.class, older))
                .isEqualTo(readAt);
        assertThat(unread(a)).isEqualTo(1);

        // TC-44: validation
        assertThat(send(post("/api/patient/notifications/read"), a, Map.of("ids", List.of())).getStatus())
                .isEqualTo(204);
        assertThat(send(post("/api/patient/notifications/read"), a, Map.of()).getStatus()).isEqualTo(400);
        List<Long> many = new ArrayList<>();
        for (long i = 1; i <= 101; i++) {
            many.add(i);
        }
        assertThat(send(post("/api/patient/notifications/read"), a, Map.of("ids", many)).getStatus()).isEqualTo(400);
        assertThat(unread(a)).isEqualTo(1);

        // TC-06/07: quyền
        assertThat(send(get("/api/patient/notifications/unread-count"), staff, null).getStatus()).isEqualTo(403);
        assertThat(send(post("/api/patient/notifications/read"), bearer("bacsi"), Map.of("ids", List.of(newest)))
                .getStatus()).isEqualTo(403);
        assertThat(send(get("/api/patient/notifications"), null, null).getStatus()).isEqualTo(401);
        assertThat(send(get("/api/patient/notifications/unread-count"), null, null).getStatus()).isEqualTo(401);
        assertThat(send(post("/api/patient/notifications/read"), null, Map.of("ids", List.of(newest))).getStatus())
                .isEqualTo(401);
        assertThat(unread(a)).isEqualTo(1);
    }

    private JsonNode page(String token, LocalDate from, LocalDate to, int page, int size) throws Exception {
        var res = send(get("/api/reception/follow-ups").param("from", from.toString()).param("to", to.toString())
                .param("q", "qafu").param("page", String.valueOf(page)).param("size", String.valueOf(size)), token, null);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        return json.readTree(body(res));
    }

    private JsonNode remind(String token, Object body) throws Exception {
        var res = send(post("/api/reception/follow-ups/remind"), token, body);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        return json.readTree(body(res));
    }

    // ---------- Dữ liệu ----------

    private long createPatientUser(String email, String name, String phone) {
        jdbc.update("""
                INSERT INTO users (email, password_hash, full_name, phone, role_id)
                SELECT ?, (SELECT password_hash FROM users WHERE username = 'benhnhan'), ?, ?, r.id
                FROM roles r WHERE r.code = 'PATIENT'
                """, email, name, phone);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private long patient(String name, Long ownerUserId) {
        seq++;
        String phone = String.format("09770034%02d", seq);
        Long id = jdbc.queryForObject("""
                INSERT INTO patient (patient_code, owner_user_id, full_name, date_of_birth, gender, phone, source)
                VALUES (?, ?, ?, DATE '1980-01-01', 'Nữ', ?, 'RECEPTION') RETURNING id
                """, Long.class, "QAFU" + seq, ownerUserId, name, phone);
        return id;
    }

    private long appointment(long patientId, LocalDate visitDate, String status) {
        seq++;
        String phone = jdbc.queryForObject("SELECT phone FROM patient WHERE id = ?", String.class, patientId);
        return jdbc.queryForObject("""
                INSERT INTO appointment (booking_code, patient_id, booker_phone, visit_date, channel, status)
                VALUES (?, ?, ?, ?, 'WEB', ?) RETURNING id
                """, Long.class, "QAFU" + seq, patientId, phone, visitDate, status);
    }

    private long visitWithRecord(long patientId, LocalDate visitDate, LocalDate followUp, boolean signed) {
        long a = appointment(patientId, visitDate, "DONE");
        jdbc.update("""
                INSERT INTO medical_record (appointment_id, symptoms, diagnosis, advice, follow_up_date, signed_at)
                VALUES (?, 'Ho', 'Viêm họng', 'Uống nhiều nước', ?, CASE WHEN ? THEN now() END)
                """, a, followUp, signed);
        return a;
    }

    // ---------- HTTP ----------

    private JsonNode list(String token, LocalDate from, LocalDate to, String q) throws Exception {
        var res = send(get("/api/reception/follow-ups").param("from", from.toString()).param("to", to.toString())
                .param("q", q), token, null);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        return json.readTree(body(res));
    }

    private static List<String> names(JsonNode res) {
        List<String> out = new ArrayList<>();
        res.at("/page/content").forEach(r -> out.add(r.get("patientName").asText()));
        return out;
    }

    private long unread(String token) throws Exception {
        return json.readTree(body(send(get("/api/patient/notifications/unread-count"), token, null))).get("count").asLong();
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req, String auth, Object body) throws Exception {
        if (auth != null) {
            req.header("Authorization", auth);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    private static String body(MockHttpServletResponse res) throws Exception {
        return res.getContentAsString(StandardCharsets.UTF_8);
    }

    private String bearer(String login) throws Exception {
        var res = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("login", login, "password", DEMO_PASSWORD))))
                .andReturn().getResponse();
        assertThat(res.getStatus()).as("đăng nhập %s", login).isEqualTo(200);
        return "Bearer " + json.readTree(body(res)).get("accessToken").asText();
    }
}
