package vn.medischedule.booking;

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
 * Tích hợp đổi lịch của bệnh nhân (spec patient-reschedule, TL Action Item 7) qua HTTP trên DB qa_*: đổi thành công giữ
 * mã lịch, giờ cũ trống lại, lỗi kín lịch không tính lần đổi, lần thứ 3 bị chặn, ngoài phạm vi 404, lễ tân 403, danh sách
 * lễ tân thấy số lần đổi. Không đặt @Transactional trên lớp.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PatientRescheduleIntegrationTest {

    private static final String DEMO_PASSWORD = "demo@123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** SĐT của test có dạng 09770009xx để dọn một lần. */
    private static final String PHONE_LIKE = "09770009__";
    private static final String ACCOUNT_PHONE = "0977000901";
    private static final String GUEST_PHONE = "0977000902";
    private static final String ROOM = "QA-RS-01";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookingRateLimiter limiter;

    long doctorUserId;
    long staffId;
    long specialtyId;
    long workShiftId;
    long patientUserId;
    String originalPatientPhone;
    String firstSlot;
    LocalDate tomorrow = LocalDate.now(ZONE).plusDays(1);
    LocalDate dayAfter = tomorrow.plusDays(1);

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
        doctorUserId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'bacsi'", Long.class);
        jdbc.update("UPDATE users SET enabled = TRUE WHERE id = ?", doctorUserId);
        specialtyId = jdbc.queryForObject("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 1", Long.class);
        jdbc.update("INSERT INTO room (name, specialty_id) VALUES (?, ?) ON CONFLICT DO NOTHING", ROOM, specialtyId);
        jdbc.update("UPDATE room SET active = TRUE, specialty_id = ? WHERE name = ?", specialtyId, ROOM);
        jdbc.update("INSERT INTO staff (user_id, full_name) SELECT id, full_name FROM users WHERE id = ? "
                + "ON CONFLICT (user_id) DO NOTHING", doctorUserId);
        jdbc.update("UPDATE staff SET active = TRUE, specialty_id = ? WHERE user_id = ?", specialtyId, doctorUserId);
        jdbc.update("UPDATE specialty SET slot_minutes = 15 WHERE id = ?", specialtyId);
        staffId = jdbc.queryForObject("SELECT id FROM staff WHERE user_id = ?", Long.class, doctorUserId);
        workShiftId = jdbc.queryForObject("SELECT id FROM work_shift WHERE active ORDER BY start_time LIMIT 1", Long.class);
        firstSlot = jdbc.queryForObject("SELECT to_char(start_time, 'HH24:MI') FROM work_shift WHERE id = ?",
                String.class, workShiftId);
        patientUserId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'benhnhan'", Long.class);
        originalPatientPhone = jdbc.queryForObject("SELECT phone FROM users WHERE id = ?", String.class, patientUserId);
        cleanUp();
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", ACCOUNT_PHONE, patientUserId);
        for (LocalDate d : new LocalDate[]{tomorrow, dayAfter}) {
            jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) "
                    + "ON CONFLICT DO NOTHING", d, workShiftId, doctorUserId);
        }
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM appointment WHERE booker_phone LIKE ? OR doctor_id = ? "
                + "OR patient_id IN (SELECT id FROM patient WHERE owner_user_id = ?)", PHONE_LIKE, staffId, patientUserId);
        jdbc.update("DELETE FROM patient WHERE phone LIKE ? OR owner_user_id = ?", PHONE_LIKE, patientUserId);
        jdbc.update("DELETE FROM shift WHERE doctor_id = ? AND work_date >= ?", staffId, tomorrow.minusDays(1));
        jdbc.update("DELETE FROM work_assignment WHERE user_id = ? AND work_date IN (?, ?)", doctorUserId, tomorrow, dayAfter);
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", originalPatientPhone, patientUserId);
    }

    @Test
    void rescheduleKeepsCodeFreesOldSlotAndListShowsCount() throws Exception {
        String token = bearer("benhnhan");
        String code = book(token, tomorrow, doctorUserId);
        long id = idOf(code);
        assertThat(startTime(id)).isEqualTo(firstSlot);

        var res = send(post("/api/patient/appointments/" + id + "/reschedule"), token,
                body(dayAfter, doctorUserId, null));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        JsonNode mine = json.readTree(body(res));
        assertThat(mine.get("bookingCode").asText()).isEqualTo(code);
        assertThat(mine.get("visitDate").asText()).isEqualTo(dayAfter.toString());
        assertThat(mine.get("rescheduleCount").asInt()).isEqualTo(1);
        assertThat(mine.get("reschedulable").asBoolean()).isTrue();
        Map<String, Object> row = jdbc.queryForMap("SELECT booking_code, reschedule_count, visit_date, symptoms, channel "
                + "FROM appointment WHERE id = ?", id);
        assertThat(row.get("booking_code")).isEqualTo(code);
        assertThat(((Number) row.get("reschedule_count")).intValue()).isEqualTo(1);
        assertThat(row.get("channel")).isEqualTo("WEB");
        assertThat(row.get("symptoms")).isEqualTo("Ho");

        // Giờ cũ của bác sĩ ngày mai trống lại: khách khác đặt cùng bác sĩ được đúng giờ đầu buổi (AC-08)
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("date", tomorrow.toString());
        g.put("workShiftId", workShiftId);
        g.put("doctorUserId", doctorUserId);
        g.put("fullName", "Khách QA đổi lịch");
        g.put("phone", GUEST_PHONE);
        var guest = send(post("/api/public/bookings"), null, g);
        assertThat(guest.getStatus()).as(body(guest)).isEqualTo(201);
        assertThat(startTime(idOf(json.readTree(body(guest)).get("bookingCode").asText()))).isEqualTo(firstSlot);

        // Lễ tân thấy lịch ở ngày mới kèm số lần đổi (AC-15)
        var list = send(get("/api/reception/appointments").param("from", dayAfter.toString())
                .param("to", dayAfter.toString()).param("q", code), bearer("letan"), null);
        JsonNode content = json.readTree(body(list)).get("content");
        assertThat(content).hasSize(1);
        assertThat(content.get(0).get("rescheduleCount").asInt()).isEqualTo(1);

        // Đổi sang không chọn bác sĩ: lịch chưa xếp, giờ / bác sĩ bỏ (AC-07)
        var unassigned = send(post("/api/patient/appointments/" + id + "/reschedule"), token,
                body(dayAfter, null, specialtyId));
        assertThat(unassigned.getStatus()).as(body(unassigned)).isEqualTo(200);
        Map<String, Object> after = jdbc.queryForMap("SELECT doctor_id, start_at, is_designated, reschedule_count "
                + "FROM appointment WHERE id = ?", id);
        assertThat(after.get("doctor_id")).isNull();
        assertThat(after.get("start_at")).isNull();
        assertThat(after.get("is_designated")).isEqualTo(false);
        assertThat(((Number) after.get("reschedule_count")).intValue()).isEqualTo(2);

        // Lần thứ 3: bị chặn (AC-02)
        var third = send(post("/api/patient/appointments/" + id + "/reschedule"), token, body(tomorrow, doctorUserId, null));
        assertThat(third.getStatus()).isEqualTo(409);
        assertThat(body(third)).contains("RESCHEDULE_LIMIT");
    }

    @Test
    void failuresDoNotCountAndScopeAndRolesAreEnforced() throws Exception {
        String token = bearer("benhnhan");
        long id = idOf(book(token, tomorrow, null));

        // Trùng lịch hiện tại (AC-09)
        var same = send(post("/api/patient/appointments/" + id + "/reschedule"), token, body(tomorrow, null, specialtyId));
        assertThat(same.getStatus()).isEqualTo(400);
        assertThat(body(same)).contains("SAME_SCHEDULE");

        // Bác sĩ kín buổi ngày kia: lịch giữ nguyên, không tính lần đổi (AC-11)
        String other = book(token, dayAfter, doctorUserId);
        jdbc.update("UPDATE shift SET max_patients = 1 WHERE doctor_id = ? AND work_date = ?", staffId, dayAfter);
        var full = send(post("/api/patient/appointments/" + id + "/reschedule"), token, body(dayAfter, doctorUserId, null));
        assertThat(full.getStatus()).as(body(full)).isEqualTo(409);
        assertThat(body(full)).contains("DOCTOR_FULL");
        Map<String, Object> row = jdbc.queryForMap("SELECT visit_date, reschedule_count FROM appointment WHERE id = ?", id);
        assertThat(row.get("visit_date").toString()).isEqualTo(tomorrow.toString());
        assertThat(((Number) row.get("reschedule_count")).intValue()).isZero();
        assertThat(other).isNotBlank();

        // Lịch ngoài phạm vi tài khoản (khách đặt): 404 như không tồn tại (AC-04)
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("date", tomorrow.toString());
        g.put("workShiftId", workShiftId);
        g.put("specialtyId", specialtyId);
        g.put("fullName", "Khách QA khác");
        g.put("phone", GUEST_PHONE);
        var guest = send(post("/api/public/bookings"), null, g);
        long foreign = idOf(json.readTree(body(guest)).get("bookingCode").asText());
        var notMine = send(post("/api/patient/appointments/" + foreign + "/reschedule"), token,
                body(dayAfter, null, specialtyId));
        assertThat(notMine.getStatus()).isEqualTo(404);
        assertThat(body(notMine)).contains("APPOINTMENT_NOT_FOUND");

        // Lễ tân không dùng API của bệnh nhân
        assertThat(send(post("/api/patient/appointments/" + id + "/reschedule"), bearer("letan"),
                body(dayAfter, null, specialtyId)).getStatus()).isEqualTo(403);

        // Đã hủy → không đổi được (AC-04, AC-14)
        jdbc.update("UPDATE appointment SET status = 'CANCELLED' WHERE id = ?", id);
        var cancelled = send(post("/api/patient/appointments/" + id + "/reschedule"), token, body(dayAfter, null, specialtyId));
        assertThat(cancelled.getStatus()).isEqualTo(409);
        assertThat(body(cancelled)).contains("NOT_RESCHEDULABLE");
    }

    // ---------- Hỗ trợ ----------

    private String book(String token, LocalDate date, Long doctor) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date.toString());
        m.put("workShiftId", workShiftId);
        if (doctor != null) m.put("doctorUserId", doctor);
        else m.put("specialtyId", specialtyId);
        m.put("symptoms", "Ho");
        var res = send(post("/api/bookings"), token, m);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        return json.readTree(body(res)).get("bookingCode").asText();
    }

    private Map<String, Object> body(LocalDate date, Long doctor, Long specialty) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date.toString());
        m.put("workShiftId", workShiftId);
        if (doctor != null) m.put("doctorUserId", doctor);
        if (specialty != null) m.put("specialtyId", specialty);
        return m;
    }

    private long idOf(String code) {
        return jdbc.queryForObject("SELECT id FROM appointment WHERE booking_code = ?", Long.class, code);
    }

    private String startTime(long id) {
        return jdbc.queryForObject("SELECT to_char(start_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'HH24:MI') FROM appointment "
                + "WHERE id = ?", String.class, id);
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req, String auth, Map<String, Object> body)
            throws Exception {
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (auth != null) req.header("Authorization", auth);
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
