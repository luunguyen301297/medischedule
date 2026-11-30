package vn.medischedule.aftercare;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Tích hợp đánh giá lượt khám (/api/patient/visit-reviews) trên DB qa_*: luồng thật đăng nhập → lấy lượt từ Lịch sử
 * khám → gửi → xem; 401/403/404/409/422/400; đua; dữ liệu lưu (AC-15); schema V31. Kịch bản:
 * docs/tests/visit-review-test-cases.md. Dùng lượt mẫu V24 (MAU24AAC/AAB/AAD...); ngày khám đặt lại bằng SQL vì V24 tính
 * theo CURRENT_DATE lúc migration chạy. Không đặt @Transactional trên lớp.
 */
@SpringBootTest
@AutoConfigureMockMvc
class VisitReviewIntegrationTest {

    private static final String DEMO_PASSWORD = "demo@123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String MOCK_EMAIL = "benhnhan.mau@example.com";
    private static final String QA_ADMIN = "qa_admin_vr";
    private static final String URL = "/api/patient/visit-reviews";
    private static final String MOCK_CODES = "('MAU24AAA','MAU24AAB','MAU24AAC','MAU24AAD','MAU24AAE','MAU24AAG')";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    LocalDate today = LocalDate.now(ZONE);
    LocalDate aacOriginalDate;
    Long aacOriginalDoctor;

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
        aacOriginalDate = jdbc.queryForObject("SELECT visit_date FROM appointment WHERE booking_code = 'MAU24AAC'",
                LocalDate.class);
        aacOriginalDoctor = jdbc.queryForObject("SELECT doctor_id FROM appointment WHERE booking_code = 'MAU24AAC'",
                Long.class);
        cleanFeedback();
        // Tài khoản mẫu V24 có mật khẩu ngẫu nhiên: dùng chung hash demo@123 của benhnhan trên DB qa_*
        jdbc.update("UPDATE users SET password_hash = (SELECT password_hash FROM users WHERE username = 'benhnhan') "
                + "WHERE email = ?", MOCK_EMAIL);
        // Lượt AAC còn trong hạn đúng ngày biên 30 (GĐ-01), bất kể V24 chạy ngày nào
        setVisitDate("MAU24AAC", today.minusDays(30));
    }

    @AfterEach
    void cleanUp() {
        cleanFeedback();
        jdbc.update("UPDATE appointment SET visit_date = ?, doctor_id = ?, status = 'DONE' WHERE booking_code = 'MAU24AAC'",
                aacOriginalDate, aacOriginalDoctor);
        jdbc.update("DELETE FROM users WHERE username = ?", QA_ADMIN);
    }

    /** TC-21/22/03 (AC-05, AC-07, AC-08, AC-15): luồng thật lấy id từ Lịch sử khám → gửi → xem; dữ liệu lưu đủ. */
    @Test
    void createThenListOwnReview() throws Exception {
        String token = mockToken();
        JsonNode history = read(send(get("/api/patient/records"), token, null), 200);
        // Hồi quy: API Lịch sử khám không đổi (3 lượt, mới nhất trước)
        assertThat(history.get("visits")).hasSize(3);
        assertThat(history.get("visitCount").asInt()).isEqualTo(3);
        long aac = history.get("visits").get(0).get("appointmentId").asLong();
        assertThat(aac).isEqualTo(apptId("MAU24AAC"));
        assertThat(read(send(get(URL), token, null), 200)).isEmpty();

        JsonNode created = read(send(post(URL), token, review(aac, 4, 5, "  Bác sĩ tận tâm  ")), 201);
        assertThat(created.get("appointmentId").asLong()).isEqualTo(aac);
        assertThat(created.get("serviceScore").asInt()).isEqualTo(4);
        assertThat(created.get("doctorScore").asInt()).isEqualTo(5);
        assertThat(created.get("comment").asText()).isEqualTo("Bác sĩ tận tâm");
        assertThat(created.get("createdAt").asText()).endsWith("+07:00");
        assertThat(created.has("doctorId")).isFalse();
        assertThat(created.has("patientId")).isFalse();

        Map<String, Object> row = jdbc.queryForMap("SELECT f.*, a.patient_id AS a_patient, a.doctor_id AS a_doctor "
                + "FROM feedback f JOIN appointment a ON a.id = f.appointment_id WHERE f.appointment_id = ?", aac);
        assertThat(row.get("patient_id")).isEqualTo(row.get("a_patient"));
        assertThat(row.get("patient_id")).isEqualTo(history.get("profile").get("id").asLong());
        assertThat(row.get("doctor_id")).isNotNull().isEqualTo(row.get("a_doctor"));
        assertThat(((Number) row.get("score_service")).intValue()).isEqualTo(4);
        assertThat(((Number) row.get("score_doctor")).intValue()).isEqualTo(5);
        assertThat(row.get("comment")).isEqualTo("Bác sĩ tận tâm");
        assertThat(row.get("nps")).isNull();
        assertThat(row.get("created_at")).isNotNull();

        JsonNode list = read(send(get(URL), token, null), 200);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("appointmentId").asLong()).isEqualTo(aac);
        assertThat(list.get(0).get("serviceScore").asInt()).isEqualTo(4);
        assertThat(list.get(0).get("comment").asText()).isEqualTo("Bác sĩ tận tâm");

        // Hồi quy: Lịch sử khám vẫn như cũ sau khi có đánh giá
        assertThat(read(send(get("/api/patient/records"), token, null), 200).get("visits")).hasSize(3);
    }

    /** TC-25 (AC-07): nhận xét chỉ khoảng trắng → NULL; không gửi nhận xét → NULL. */
    @Test
    void blankCommentIsNull() throws Exception {
        long aac = apptId("MAU24AAC");
        JsonNode created = read(send(post(URL), mockToken(), review(aac, 3, 3, "   \n ")), 201);
        assertThat(created.get("comment").isNull()).isTrue();
        assertThat(jdbc.queryForObject("SELECT comment FROM feedback WHERE appointment_id = ?", String.class, aac))
                .isNull();
    }

    /** TC-23 (AC-08): danh sách chỉ của tài khoản đang đăng nhập. */
    @Test
    void listIsScopedToAccount() throws Exception {
        read(send(post(URL), mockToken(), review(apptId("MAU24AAC"), 5, 5, null)), 201);
        assertThat(read(send(get(URL), bearer("benhnhan"), null), 200)).isEmpty();
    }

    /** TC-24 (AC-15): bác sĩ ghi tại thời điểm gửi, đổi bác sĩ lượt khám sau đó không đổi đánh giá. */
    @Test
    void doctorIsSnapshotAtSubmit() throws Exception {
        long aac = apptId("MAU24AAC");
        read(send(post(URL), mockToken(), review(aac, 4, 4, null)), 201);
        // FK gộp (shift_id, doctor_id) + ck_appointment_assigned: bỏ xếp bác sĩ của lượt (3 cột NULL) rồi trả lại
        Map<String, Object> slot = jdbc.queryForMap("SELECT shift_id, start_at FROM appointment WHERE id = ?", aac);
        jdbc.update("UPDATE appointment SET doctor_id = NULL, shift_id = NULL, start_at = NULL WHERE id = ?", aac);
        try {
            assertThat(jdbc.queryForObject("SELECT doctor_id FROM feedback WHERE appointment_id = ?", Long.class, aac))
                    .isNotNull().isEqualTo(aacOriginalDoctor);
        } finally {
            jdbc.update("UPDATE appointment SET doctor_id = ?, shift_id = ?, start_at = ? WHERE id = ?",
                    aacOriginalDoctor, slot.get("shift_id"), slot.get("start_at"), aac);
        }
    }

    /** TC-26 (AC-10): gửi lần 2 → 409, giữ đánh giá lần 1. */
    @Test
    void secondReviewIs409() throws Exception {
        String token = mockToken();
        long aac = apptId("MAU24AAC");
        read(send(post(URL), token, review(aac, 4, 5, "Lần 1")), 201);
        var res = send(post(URL), token, review(aac, 1, 1, "Lần 2"));
        assertError(res, 409, "REVIEW_EXISTS", "Lượt khám này đã được đánh giá");
        assertThat(feedbackCount(aac)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT comment FROM feedback WHERE appointment_id = ?", String.class, aac))
                .isEqualTo("Lần 1");
    }

    /** TC-27 (AC-10): hai yêu cầu đồng thời → đúng một 201 + một 409, không 500; 5 vòng. */
    @Test
    void concurrentReviewsOnlyOneWins() throws Exception {
        String token = mockToken();
        long aac = apptId("MAU24AAC");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                cleanFeedback();
                CountDownLatch start = new CountDownLatch(1);
                List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    int score = i + 1;
                    futures.add(pool.submit(() -> {
                        start.await();
                        return send(post(URL), token, review(aac, score, score, null));
                    }));
                }
                start.countDown();
                List<Integer> statuses = new ArrayList<>();
                for (var f : futures) {
                    var res = f.get();
                    statuses.add(res.getStatus());
                    if (res.getStatus() == 409) {
                        assertThat(read(res, 409).get("code").asText()).isEqualTo("REVIEW_EXISTS");
                    }
                }
                assertThat(statuses).as("vòng %d", round).containsExactlyInAnyOrder(201, 409);
                assertThat(feedbackCount(aac)).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** TC-32/33 (AC-11): ngày 31 và lượt cũ (AAB) → 422, không lưu. Ngày 30 đã đạt ở các test trên. */
    @Test
    void expiredVisitIs422() throws Exception {
        String token = mockToken();
        long aac = apptId("MAU24AAC");
        setVisitDate("MAU24AAC", today.minusDays(31));
        String msg = "Đã quá thời hạn đánh giá (30 ngày sau ngày khám)";
        assertError(send(post(URL), token, review(aac, 4, 4, null)), 422, "REVIEW_EXPIRED", msg);
        long aab = apptId("MAU24AAB");
        assertError(send(post(URL), token, review(aab, 4, 4, null)), 422, "REVIEW_EXPIRED", msg);
        assertThat(feedbackCount(aac) + feedbackCount(aab)).isZero();
    }

    /**
     * TC-34…37 (AC-12): lượt của tài khoản khác, chưa ký (AAD), chưa DONE, vắng mặt (AAE), sắp tới (AAG), không tồn tại
     * → cùng 404 RECORD_NOT_FOUND, cùng body; không lưu.
     */
    @Test
    void foreignUnsignedNotDoneAndMissingAreSame404() throws Exception {
        String missingBody = body(send(post(URL), mockToken(), review(999_999_999L, 4, 4, null)));
        assertThat(json.readTree(missingBody).get("code").asText()).isEqualTo("RECORD_NOT_FOUND");

        long aac = apptId("MAU24AAC");
        var foreign = send(post(URL), bearer("benhnhan"), review(aac, 4, 4, null));
        assertThat(foreign.getStatus()).isEqualTo(404);
        assertThat(body(foreign)).isEqualTo(missingBody);

        String token = mockToken();
        for (String code : List.of("MAU24AAD", "MAU24AAE", "MAU24AAG")) {
            var res = send(post(URL), token, review(apptId(code), 4, 4, null));
            assertThat(res.getStatus()).as(code).isEqualTo(404);
            assertThat(body(res)).as(code).isEqualTo(missingBody);
        }
        // Bệnh án đã ký nhưng lượt chưa DONE (không có API đổi trạng thái ngược → SQL)
        jdbc.update("UPDATE appointment SET status = 'IN_PROGRESS' WHERE id = ?", aac);
        var notDone = send(post(URL), token, review(aac, 4, 4, null));
        assertThat(notDone.getStatus()).isEqualTo(404);
        assertThat(body(notDone)).isEqualTo(missingBody);
        assertThat(count("SELECT count(*) FROM feedback f JOIN appointment a ON a.id = f.appointment_id "
                + "WHERE a.booking_code IN " + MOCK_CODES)).isZero();
    }

    /** TC-39…42 (AC-13): lỗi theo từng trường; 1000 ký tự được, 1001 bị từ chối; kiểu sai không 500. */
    @Test
    void validationErrorsHaveFields() throws Exception {
        String token = mockToken();
        long aac = apptId("MAU24AAC");

        JsonNode range = read(send(post(URL), token, review(aac, 0, 6, null)), 400);
        assertThat(range.get("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(range.get("fields").has("serviceScore")).isTrue();
        assertThat(range.get("fields").has("doctorScore")).isTrue();

        Map<String, Object> noDoctor = review(aac, 4, 4, null);
        noDoctor.remove("doctorScore");
        assertThat(read(send(post(URL), token, noDoctor), 400).get("fields").has("doctorScore")).isTrue();
        Map<String, Object> noVisit = review(aac, 4, 4, null);
        noVisit.remove("appointmentId");
        assertThat(read(send(post(URL), token, noVisit), 400).get("fields").has("appointmentId")).isTrue();

        assertThat(read(send(post(URL), token, review(aac, 4, 4, "a".repeat(1001))), 400).get("fields")
                .has("comment")).isTrue();

        Map<String, Object> text = review(aac, 4, 4, null);
        text.put("serviceScore", "abc");
        assertThat(send(post(URL), token, text).getStatus()).isEqualTo(400);
        // Jackson mặc định ép 4.5 → 4: chỉ cần không 500 (phiên task chốt)
        Map<String, Object> decimal = review(aac, 4, 4, null);
        decimal.put("serviceScore", 4.5);
        assertThat(send(post(URL), token, decimal).getStatus()).isLessThan(500);
        cleanFeedback();

        assertThat(feedbackCount(aac)).isZero();
        read(send(post(URL), token, review(aac, 4, 4, "b".repeat(1000))), 201);
    }

    /** TC-43/44 (AC-14): chưa đăng nhập 401; ADMIN, DOCTOR, RECEPTIONIST, PHARMACIST 403; không lưu. */
    @Test
    void anonymous401AndStaffRoles403() throws Exception {
        jdbc.update("INSERT INTO users (email, username, password_hash, full_name, role_id) VALUES (?, ?, "
                + "(SELECT password_hash FROM users WHERE username = 'benhnhan'), 'QA Admin', "
                + "(SELECT id FROM roles WHERE code = 'ADMIN'))", "qa.admin.vr@example.com", QA_ADMIN);
        long aac = apptId("MAU24AAC");
        Map<String, Object> body = review(aac, 4, 4, null);
        assertThat(send(get(URL), null, null).getStatus()).isEqualTo(401);
        assertThat(send(post(URL), null, body).getStatus()).isEqualTo(401);
        for (String staff : List.of(QA_ADMIN, "bacsi", "letan", "duocsi")) {
            String token = bearer(staff);
            assertThat(send(get(URL), token, null).getStatus()).as(staff).isEqualTo(403);
            assertThat(send(post(URL), token, body).getStatus()).as(staff).isEqualTo(403);
        }
        assertThat(feedbackCount(aac)).isZero();
    }

    /** TC-46/47 (AC-13, AC-15): schema V31 và CHECK ở DB là lớp chặn cuối. */
    @Test
    void migrationV31Schema() {
        assertThat(jdbc.queryForObject("SELECT is_nullable FROM information_schema.columns "
                + "WHERE table_name = 'feedback' AND column_name = 'nps'", String.class)).isEqualTo("YES");
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_name = 'feedback'",
                String.class)).contains("score_service", "patient_id", "doctor_id");
        assertThat(count("SELECT count(*) FROM pg_indexes WHERE tablename = 'feedback' "
                + "AND indexname IN ('idx_feedback_patient', 'idx_feedback_doctor')")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM pg_constraint WHERE conname = 'chk_feedback_comment_len'")).isEqualTo(1);

        long aac = apptId("MAU24AAC");
        assertThat(insertFails(aac, 6, null)).as("score_service 6").isTrue();
        assertThat(insertFails(aac, 4, "c".repeat(1001))).as("comment 1001").isTrue();
        assertThat(feedbackCount(aac)).isZero();
    }

    // ---------- Hỗ trợ ----------

    private boolean insertFails(long appointmentId, int service, String comment) {
        try {
            jdbc.update("INSERT INTO feedback (appointment_id, score_service, score_doctor, comment) VALUES (?, ?, 4, ?)",
                    appointmentId, service, comment);
            return false;
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            return true;
        }
    }

    private void cleanFeedback() {
        jdbc.update("DELETE FROM feedback WHERE appointment_id IN (SELECT id FROM appointment WHERE booking_code IN "
                + MOCK_CODES + ")");
    }

    private void setVisitDate(String code, LocalDate date) {
        jdbc.update("UPDATE appointment SET visit_date = ? WHERE booking_code = ?", date, code);
    }

    private static Map<String, Object> review(long appointmentId, int service, int doctor, String comment) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("appointmentId", appointmentId);
        m.put("serviceScore", service);
        m.put("doctorScore", doctor);
        if (comment != null) {
            m.put("comment", comment);
        }
        return m;
    }

    private void assertError(MockHttpServletResponse res, int status, String code, String message) throws Exception {
        JsonNode b = read(res, status);
        assertThat(b.get("code").asText()).isEqualTo(code);
        assertThat(b.get("message").asText()).isEqualTo(message);
    }

    private JsonNode read(MockHttpServletResponse res, int status) throws Exception {
        assertThat(res.getStatus()).as(body(res)).isEqualTo(status);
        return json.readTree(body(res));
    }

    private long apptId(String code) {
        return jdbc.queryForObject("SELECT id FROM appointment WHERE booking_code = ?", Long.class, code);
    }

    private long feedbackCount(long appointmentId) {
        return jdbc.queryForObject("SELECT count(*) FROM feedback WHERE appointment_id = ?", Long.class, appointmentId);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private String mockToken() throws Exception {
        return bearer(MOCK_EMAIL);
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
