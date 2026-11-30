package vn.medischedule.patient;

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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.booking.service.BookingRateLimiter;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Tích hợp khu bệnh nhân (/api/patient/**) trên DB qa_*: migration V23/V24, phân quyền theo vai trò, đặt hộ → xem →
 * tự hủy, không truy cập được lịch / bệnh án của tài khoản khác. Không đặt @Transactional trên lớp.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PatientAreaIntegrationTest {

    private static final String DEMO_PASSWORD = "demo@123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** SĐT của test có dạng 09770008xx để dọn một lần. */
    private static final String PHONE_LIKE = "09770008__";
    private static final String OTHER_PHONE = "0977000801";
    private static final String MOCK_EMAIL = "benhnhan.mau@example.com";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookingRateLimiter limiter;

    long workShiftId;
    LocalDate tomorrow = LocalDate.now(ZONE).plusDays(1);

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
        ((Map<?, ?>) ReflectionTestUtils.getField(limiter, "hits")).clear();
        workShiftId = jdbc.queryForObject("SELECT id FROM work_shift WHERE active ORDER BY start_time DESC LIMIT 1",
                Long.class);
        cleanUp();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM appointment WHERE booker_phone LIKE ?", PHONE_LIKE);
        jdbc.update("DELETE FROM patient WHERE phone LIKE ?", PHONE_LIKE);
    }

    @Test
    void migrationsAddColumnsAndMockPatientAccountOnly() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'appointment' "
                + "AND column_name IN ('booked_by_user_id', 'cancelled_at')", Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE indexname = 'idx_appointment_booked_by'",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT r.code FROM users u JOIN roles r ON r.id = u.role_id WHERE u.email = ?",
                String.class, MOCK_EMAIL)).isEqualTo("PATIENT");
        long owner = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MOCK_EMAIL);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE owner_user_id = ?", Long.class, owner))
                .isEqualTo(2L);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM medical_record mr JOIN appointment a ON a.id = mr.appointment_id
                JOIN patient p ON p.id = a.patient_id
                WHERE p.owner_user_id = ? AND a.status = 'DONE' AND mr.signed_at IS NOT NULL
                """, Long.class, owner)).isGreaterThanOrEqualTo(3L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booked_by_user_id = ? "
                + "AND patient_id NOT IN (SELECT id FROM patient WHERE owner_user_id = ?)", Long.class, owner, owner))
                .isEqualTo(1L);
    }

    @Test
    void staffRolesAreForbidden() throws Exception {
        String token = bearer("letan");
        assertThat(send(get("/api/patient/appointments"), token, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/patient/profiles"), token, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/patient/records"), token, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/patient/records/1"), token, null).getStatus()).isEqualTo(403);
        assertThat(send(post("/api/patient/appointments/1/cancel"), token, Map.of("reason", "x")).getStatus())
                .isEqualTo(403);
        assertThat(send(get("/api/patient/appointments"), null, null).getStatus()).isEqualTo(401);
    }

    @Test
    void bookForOtherThenSeeAndCancelOwnButNotOthers() throws Exception {
        String token = bearer("benhnhan");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("date", tomorrow.toString());
        body.put("workShiftId", workShiftId);
        body.put("other", Map.of("fullName", "Người Được Đặt Hộ", "phone", OTHER_PHONE));
        var booked = send(post("/api/bookings"), token, body);
        assertThat(booked.getStatus()).as(body(booked)).isEqualTo(201);
        String code = json.readTree(body(booked)).get("bookingCode").asText();

        // Lịch đặt hộ hiện trong danh sách với quan hệ BOOKED_FOR, có trong bộ chọn, hủy được (AC-04b, AC-05, AC-14)
        JsonNode list = json.readTree(body(send(get("/api/patient/appointments"), token, null)));
        JsonNode mine = find(list.get("items"), code);
        assertThat(mine).isNotNull();
        assertThat(mine.get("relation").asText()).isEqualTo("BOOKED_FOR");
        assertThat(mine.get("hasRecord").asBoolean()).isFalse();
        assertThat(mine.get("cancellable").asBoolean()).isTrue();
        assertThat(list.get("cancelBeforeHours").asInt()).isPositive();
        boolean inPeople = false;
        for (JsonNode p : list.get("people")) {
            inPeople |= p.get("patientId").asLong() == mine.get("patientId").asLong()
                    && "BOOKED_FOR".equals(p.get("relation").asText());
        }
        assertThat(inPeople).isTrue();

        // Lý do rỗng → 400; hủy → CANCELLED + ngày hủy; hủy lần hai → 409 (AC-15, AC-17, AC-19)
        long id = mine.get("id").asLong();
        assertThat(send(post("/api/patient/appointments/" + id + "/cancel"), token, Map.of("reason", " ")).getStatus())
                .isEqualTo(400);
        var cancel = send(post("/api/patient/appointments/" + id + "/cancel"), token, Map.of("reason", "Bận việc đột xuất"));
        assertThat(cancel.getStatus()).as(body(cancel)).isEqualTo(200);
        JsonNode after = json.readTree(body(cancel));
        assertThat(after.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(after.get("cancelledAt").isNull()).isFalse();
        assertThat(after.get("cancelReason").asText()).isEqualTo("Bận việc đột xuất");
        var again = send(post("/api/patient/appointments/" + id + "/cancel"), token, Map.of("reason", "x"));
        assertThat(again.getStatus()).isEqualTo(409);
        assertThat(body(again)).contains("NOT_CANCELLABLE");

        // Lịch / bệnh án của tài khoản mẫu khác: 404 như không tồn tại (AC-18, AC-35)
        Long otherAppt = jdbc.query("SELECT id FROM appointment WHERE booking_code = 'MAU24AAG'",
                rs -> rs.next() ? rs.getLong(1) : null);
        if (otherAppt != null) {
            var foreign = send(post("/api/patient/appointments/" + otherAppt + "/cancel"), token, Map.of("reason", "x"));
            assertThat(foreign.getStatus()).isEqualTo(404);
            assertThat(body(foreign)).contains("APPOINTMENT_NOT_FOUND");
        }
        Long otherRecord = jdbc.query("SELECT mr.appointment_id FROM medical_record mr JOIN appointment a "
                + "ON a.id = mr.appointment_id WHERE a.booking_code = 'MAU24AAA'", rs -> rs.next() ? rs.getLong(1) : null);
        if (otherRecord != null) {
            var foreign = send(get("/api/patient/records/" + otherRecord), token, null);
            assertThat(foreign.getStatus()).isEqualTo(404);
            assertThat(body(foreign)).contains("RECORD_NOT_FOUND");
            var file = send(get("/api/patient/records/" + otherRecord + "/lab-orders/1/file"), token, null);
            assertThat(file.getStatus()).isEqualTo(404);
        }
    }

    // ---------- Hỗ trợ ----------

    private static JsonNode find(JsonNode items, String code) {
        for (JsonNode i : items) {
            if (code.equals(i.get("bookingCode").asText())) {
                return i;
            }
        }
        return null;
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
