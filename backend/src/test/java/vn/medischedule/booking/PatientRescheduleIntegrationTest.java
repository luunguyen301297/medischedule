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
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Callable;
import java.util.List;
import java.util.ArrayList;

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
    private static final String QA_ADMIN = "qa_admin_rs";
    private static final String CANCEL_KEY = "booking.cancel_before_hours";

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
        // QA: dọn phần test QA thêm
        jdbc.update("DELETE FROM work_assignment WHERE user_id = ? AND work_date = ?", doctorUserId, LocalDate.now(ZONE));
        jdbc.update("DELETE FROM users WHERE username = ?", QA_ADMIN);
        jdbc.update("UPDATE system_setting SET value = '2' WHERE setting_key = ?", CANCEL_KEY);
    }

    /** remove-patient-relatives AC-12: lịch đặt hộ không SĐT (chưa có hồ sơ) đổi lịch được, vẫn chưa gắn hồ sơ. */
    @Test
    void bookedForOtherWithoutProfileCanBeRescheduled() throws Exception {
        String token = bearer("benhnhan");
        long id = idOf(bookOther(token, tomorrow, ""));
        assertThat(jdbc.queryForObject("SELECT patient_id FROM appointment WHERE id = ?", Long.class, id)).isNull();

        var res = send(post("/api/patient/appointments/" + id + "/reschedule"), token, body(dayAfter, null, specialtyId));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        JsonNode mine = json.readTree(body(res));
        assertThat(mine.get("visitDate").asText()).isEqualTo(dayAfter.toString());
        assertThat(mine.get("rescheduleCount").asInt()).isEqualTo(1);
        assertThat(mine.get("forSelf").asBoolean()).isFalse();
        assertThat(mine.get("patientId").isNull()).isTrue();
        assertThat(mine.get("patientName").asText()).isEqualTo("Người QA đổi lịch");
        assertThat(mine.get("personKey").asText()).isEqualTo("n:người qa đổi lịch");
        Map<String, Object> row = jdbc.queryForMap("SELECT patient_id, patient_name, booker_phone FROM appointment "
                + "WHERE id = ?", id);
        assertThat(row.get("patient_id")).isNull();
        assertThat(row.get("patient_name")).isEqualTo("Người QA đổi lịch");
        assertThat(row.get("booker_phone")).isEqualTo(ACCOUNT_PHONE);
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

    // =====================================================================================================
    // QA (docs/tests/patient-reschedule-test-plan.md) — nhánh test dev chưa có. Mọi lệnh gọi qua HTTP.
    // =====================================================================================================

    /** TC-02, TC-14 (AC-01, AC-04): danh sách có cờ đổi lịch; ẩn danh 401, mọi vai trò nhân viên 403. */
    @Test
    void qaListFlagsAndAnonymousAndEveryStaffRoleRejected() throws Exception {
        String token = bearer("benhnhan");
        String code = book(token, tomorrow, null);
        long id = idOf(code);
        JsonNode mine = findCode(json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items"), code);
        assertThat(mine.get("rescheduleCount").asInt()).isZero();
        assertThat(mine.get("reschedulable").asBoolean()).isTrue();

        jdbc.update("INSERT INTO users (email, username, password_hash, full_name, role_id) VALUES (?, ?, "
                + "(SELECT password_hash FROM users WHERE username = 'benhnhan'), 'QA Admin', "
                + "(SELECT id FROM roles WHERE code = 'ADMIN'))", "qa.admin.rs@example.com", QA_ADMIN);
        String url = "/api/patient/appointments/" + id + "/reschedule";
        assertThat(send(post(url), null, body(dayAfter, null, specialtyId)).getStatus()).isEqualTo(401);
        for (String staff : List.of(QA_ADMIN, "bacsi", "letan", "duocsi")) {
            assertThat(send(post(url), bearer(staff), body(dayAfter, null, specialtyId)).getStatus()).as(staff)
                    .isEqualTo(403);
        }
        assertThat(count(id)).isZero();
        assertThat(visitDate(id)).isEqualTo(tomorrow.toString());
    }

    /** TC-08 + biên lịch cũ (AC-03): hạn đổi theo setting; lịch cũ thiếu giờ và buổi → 409, không 500. */
    @Test
    void qaTooLateUsesSettingAndLegacyRowWithoutTimeIs409() throws Exception {
        String token = bearer("benhnhan");
        String code = book(token, tomorrow, null);
        long id = idOf(code);
        String url = "/api/patient/appointments/" + id + "/reschedule";

        jdbc.update("UPDATE system_setting SET value = '500' WHERE setting_key = ?", CANCEL_KEY);
        var late = send(post(url), token, body(dayAfter, null, specialtyId));
        assertThat(late.getStatus()).isEqualTo(409);
        JsonNode err = json.readTree(body(late));
        assertThat(err.get("code").asText()).isEqualTo("RESCHEDULE_TOO_LATE");
        assertThat(err.get("message").asText()).isEqualTo("Chỉ đổi được trước giờ hẹn 500 giờ. Vui lòng gọi phòng khám.");
        JsonNode mine = findCode(json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items"), code);
        assertThat(mine.get("reschedulable").asBoolean()).isFalse();
        jdbc.update("UPDATE system_setting SET value = '2' WHERE setting_key = ?", CANCEL_KEY);

        jdbc.update("UPDATE appointment SET start_at = NULL, work_shift_id = NULL WHERE id = ?", id);
        var legacy = send(post(url), token, body(dayAfter, null, specialtyId));
        assertThat(legacy.getStatus()).as(body(legacy)).isEqualTo(409);
        assertThat(body(legacy)).contains("RESCHEDULE_TOO_LATE");
        assertThat(count(id)).isZero();
    }

    /** TC-12/13/29 (AC-04, AC-14, GĐ-08): phạm vi, trạng thái, lịch đặt hộ và lịch lễ tân đặt cho hồ sơ của mình. */
    @Test
    void qaScopeStatusBookedForAndReceptionBookedOwnProfile() throws Exception {
        String token = bearer("benhnhan");
        String letan = bearer("letan");

        // Lễ tân hủy trước → bệnh nhân đổi: 409, giữ lý do của lễ tân (AC-14)
        long a = idOf(book(token, tomorrow, null));
        assertThat(send(post("/api/reception/appointments/" + a + "/cancel"), letan, Map.of("reason", "Khách gọi hủy"))
                .getStatus()).isEqualTo(200);
        var r1 = send(post("/api/patient/appointments/" + a + "/reschedule"), token, body(dayAfter, null, specialtyId));
        assertThat(r1.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(r1)).get("message").asText()).isEqualTo("Lịch đã thay đổi trạng thái, vui lòng tải lại");
        assertThat(jdbc.queryForObject("SELECT cancel_reason FROM appointment WHERE id = ?", String.class, a))
                .isEqualTo("Khách gọi hủy");

        // Đã check-in (check-in thật chỉ làm được hôm nay → SQL) → 409
        long b = idOf(book(token, tomorrow, null));
        jdbc.update("UPDATE appointment SET status = 'CHECKED_IN' WHERE id = ?", b);
        assertThat(body(send(post("/api/patient/appointments/" + b + "/reschedule"), token,
                body(dayAfter, null, specialtyId)))).contains("NOT_RESCHEDULABLE");
        assertThat(count(b)).isZero();

        // Lịch tài khoản khác (NO_SHOW mẫu V24) và id không tồn tại: cùng 404
        String missing = body(send(post("/api/patient/appointments/999999999/reschedule"), token,
                body(dayAfter, null, specialtyId)));
        assertThat(missing).contains("APPOINTMENT_NOT_FOUND");
        Long foreign = jdbc.query("SELECT id FROM appointment WHERE booking_code = 'MAU24AAE'",
                rs -> rs.next() ? rs.getLong(1) : null);
        if (foreign != null) {
            var res = send(post("/api/patient/appointments/" + foreign + "/reschedule"), token,
                    body(dayAfter, null, specialtyId));
            assertThat(res.getStatus()).isEqualTo(404);
            assertThat(body(res)).isEqualTo(missing);
        }

        // Lịch đặt hộ người ngoài tài khoản: đổi được (US-02, giống hủy)
        long other = idOf(bookOther(token, tomorrow, "0977000911"));
        var r2 = send(post("/api/patient/appointments/" + other + "/reschedule"), token, body(dayAfter, null, specialtyId));
        assertThat(r2.getStatus()).as(body(r2)).isEqualTo(200);
        assertThat(json.readTree(body(r2)).get("forSelf").asBoolean()).isFalse();

        // Lễ tân đặt hộ cho hồ sơ của tài khoản: bệnh nhân đổi được (GĐ-08)
        long self = jdbc.queryForObject("SELECT id FROM patient WHERE owner_user_id = ?",
                Long.class, patientUserId);
        Map<String, Object> staff = new LinkedHashMap<>();
        staff.put("date", tomorrow.toString());
        staff.put("workShiftId", workShiftId);
        staff.put("phone", ACCOUNT_PHONE);
        staff.put("patientId", self);
        var desk = send(post("/api/reception/appointments"), letan, staff);
        assertThat(desk.getStatus()).as(body(desk)).isEqualTo(201);
        long deskId = json.readTree(body(desk)).get("id").asLong();
        var r3 = send(post("/api/patient/appointments/" + deskId + "/reschedule"), token, body(dayAfter, null, specialtyId));
        assertThat(r3.getStatus()).as(body(r3)).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT channel FROM appointment WHERE id = ?", String.class, deskId))
                .isEqualTo("STAFF");
    }

    /** TC-23 (AC-10): lịch mới không hợp lệ → lỗi như đặt mới, lịch hiện tại giữ nguyên, không tính lần đổi. */
    @Test
    void qaInvalidNewScheduleKeepsAppointmentAndCount() throws Exception {
        String token = bearer("benhnhan");
        long id = idOf(book(token, tomorrow, doctorUserId));
        String start = startTime(id);
        String url = "/api/patient/appointments/" + id + "/reschedule";
        LocalDate today = LocalDate.now(ZONE);

        List<Map<String, Object>> bad = new ArrayList<>();
        bad.add(body(today.minusDays(1), null, specialtyId));
        bad.add(body(today.plusDays(7), null, specialtyId));
        Map<String, Object> noShift = body(dayAfter, null, specialtyId);
        noShift.put("workShiftId", 999_999);
        bad.add(noShift);
        bad.add(body(dayAfter, null, 999_999L));                      // chuyên khoa không hoạt động
        bad.add(body(tomorrow.plusDays(2), doctorUserId, null));       // bác sĩ không làm buổi đó
        Map<String, Object> noDate = body(dayAfter, null, specialtyId);
        noDate.remove("date");
        bad.add(noDate);
        for (Map<String, Object> b : bad) {
            var res = send(post(url), token, b);
            assertThat(res.getStatus()).as("%s → %s", b, body(res)).isBetween(400, 409);
            assertThat(json.readTree(body(res)).get("message").asText()).isNotBlank();
        }
        assertThat(count(id)).isZero();
        assertThat(visitDate(id)).isEqualTo(tomorrow.toString());
        assertThat(startTime(id)).isEqualTo(start);
        assertThat(jdbc.queryForObject("SELECT doctor_id FROM appointment WHERE id = ?", Long.class, id)).isEqualTo(staffId);
    }

    /** TC-26/27 (AC-12): giới hạn 2 lịch/ngày ở ngày mới; đổi trong cùng ngày không bị chính lịch đó chặn. */
    @Test
    void qaPerDayLimitOnNewDateButNotAgainstItself() throws Exception {
        String token = bearer("benhnhan");
        long l = idOf(book(token, tomorrow, null));
        book(token, dayAfter, null);
        book(token, dayAfter, null);
        var blocked = send(post("/api/patient/appointments/" + l + "/reschedule"), token, body(dayAfter, null, null));
        assertThat(blocked.getStatus()).as(body(blocked)).isEqualTo(409);
        assertThat(body(blocked)).contains("TOO_MANY_PENDING");
        assertThat(count(l)).isZero();
        assertThat(visitDate(l)).isEqualTo(tomorrow.toString());

        book(token, tomorrow, null); // ngày mai đủ 2 lịch chờ, gồm chính l
        long otherShift = jdbc.queryForObject("SELECT id FROM work_shift WHERE active AND id <> ? ORDER BY start_time "
                + "DESC LIMIT 1", Long.class, workShiftId);
        Map<String, Object> sameDay = body(tomorrow, null, specialtyId);
        sameDay.put("workShiftId", otherShift);
        var ok = send(post("/api/patient/appointments/" + l + "/reschedule"), token, sameDay);
        assertThat(ok.getStatus()).as(body(ok)).isEqualTo(200);
        assertThat(count(l)).isEqualTo(1);
    }

    /** TC-28 (AC-13): đổi lịch và khách đặt cùng giờ trống cuối của bác sĩ — không bao giờ trùng giờ. */
    @Test
    void qaConcurrentRescheduleAndGuestBookingNeverDoubleBookLastSlot() throws Exception {
        String token = bearer("benhnhan");
        String letan = bearer("letan");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 3; round++) {
                jdbc.update("DELETE FROM appointment WHERE doctor_id = ? AND visit_date = ?", staffId, dayAfter);
                jdbc.update("DELETE FROM shift WHERE doctor_id = ? AND work_date = ?", staffId, dayAfter);
                long l = idOf(bookOther(token, tomorrow, "097700092" + round));
                Map<String, Object> desk = new LinkedHashMap<>();
                desk.put("date", dayAfter.toString());
                desk.put("workShiftId", workShiftId);
                desk.put("doctorUserId", doctorUserId);
                desk.put("startTime", firstSlot);
                desk.put("phone", "097700093" + round);
                desk.put("newPatient", Map.of("fullName", "Khách quầy QA " + round, "gender", "Nữ"));
                assertThat(send(post("/api/reception/appointments"), letan, desk).getStatus()).isEqualTo(201);
                jdbc.update("UPDATE shift SET max_patients = 2 WHERE doctor_id = ? AND work_date = ?", staffId, dayAfter);

                Map<String, Object> g = new LinkedHashMap<>();
                g.put("date", dayAfter.toString());
                g.put("workShiftId", workShiftId);
                g.put("doctorUserId", doctorUserId);
                g.put("fullName", "Khách tranh giờ " + round);
                g.put("phone", "097700094" + round);
                CountDownLatch go = new CountDownLatch(1);
                Callable<Integer> patient = () -> {
                    go.await();
                    return send(post("/api/patient/appointments/" + l + "/reschedule"), token,
                            body(dayAfter, doctorUserId, null)).getStatus();
                };
                Callable<Integer> guest = () -> {
                    go.await();
                    return send(post("/api/public/bookings").with(r -> {
                        r.setRemoteAddr("10.88.0." + (10 + l % 200));
                        return r;
                    }), null, g).getStatus();
                };
                Future<Integer> p = pool.submit(patient);
                Future<Integer> q = pool.submit(guest);
                go.countDown();
                int ps = p.get();
                int gs = q.get();
                assertThat(ps).as("vòng %d bệnh nhân", round).isIn(200, 409);
                assertThat(gs).as("vòng %d khách", round).isIn(201, 409);
                assertThat((ps == 200 ? 1 : 0) + (gs == 201 ? 1 : 0)).as("vòng %d: %d / %d", round, ps, gs).isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT count(*) - count(DISTINCT start_at) FROM appointment "
                        + "WHERE doctor_id = ? AND visit_date = ? AND status <> 'CANCELLED'", Long.class, staffId, dayAfter))
                        .isZero();
                assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE doctor_id = ? AND visit_date = ? "
                        + "AND status <> 'CANCELLED'", Long.class, staffId, dayAfter)).isEqualTo(2L);
                if (ps != 200) {
                    assertThat(count(l)).isZero();
                    assertThat(visitDate(l)).isEqualTo(tomorrow.toString());
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** TC-32/33 (AC-15): lễ tân không còn thấy lịch ở ngày cũ; đổi sang hôm nay → check-in vào đúng hàng đợi bác sĩ mới. */
    @Test
    void qaReceptionListAndQueueFollowNewSchedule() throws Exception {
        String token = bearer("benhnhan");
        String letan = bearer("letan");
        String code = book(token, tomorrow, null);
        long id = idOf(code);
        LocalDate today = LocalDate.now(ZONE);
        Long openShift = jdbc.query("SELECT id FROM work_shift WHERE active AND start_time > "
                + "(now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::time + interval '3 hours' ORDER BY start_time LIMIT 1", rs -> rs.next() ? rs.getLong(1) : null);
        if (openShift == null) {
            return; // không còn buổi nào chưa bắt đầu hôm nay: phần hàng đợi kiểm ở Chạy thật
        }
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                today, openShift, doctorUserId);
        Map<String, Object> toToday = body(today, doctorUserId, null);
        toToday.put("workShiftId", openShift);
        var res = send(post("/api/patient/appointments/" + id + "/reschedule"), token, toToday);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);

        JsonNode oldDay = json.readTree(body(send(get("/api/reception/appointments").param("from", tomorrow.toString())
                .param("to", tomorrow.toString()).param("size", "100"), letan, null))).get("content");
        assertThat(findCode(oldDay, code)).isNull();
        JsonNode newDay = json.readTree(body(send(get("/api/reception/appointments").param("from", today.toString())
                .param("to", today.toString()).param("size", "100"), letan, null))).get("content");
        JsonNode row = findCode(newDay, code);
        assertThat(row.get("rescheduleCount").asInt()).isEqualTo(1);
        assertThat(row.get("doctorUserId").asLong()).isEqualTo(doctorUserId);

        var checkIn = send(post("/api/reception/appointments/" + id + "/check-in"), letan, Map.of());
        assertThat(checkIn.getStatus()).as(body(checkIn)).isEqualTo(200);
        JsonNode queue = json.readTree(body(send(get("/api/reception/queue").param("workShiftId", String.valueOf(openShift)),
                letan, null)));
        assertThat(queue.toString()).contains(code);
    }

    // ---------- Hỗ trợ (QA) ----------

    private String bookOther(String token, LocalDate date, String phone) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date.toString());
        m.put("workShiftId", workShiftId);
        m.put("specialtyId", specialtyId);
        m.put("other", Map.of("fullName", "Người QA đổi lịch " + phone, "phone", phone));
        var res = send(post("/api/bookings"), token, m);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        return json.readTree(body(res)).get("bookingCode").asText();
    }

    private static JsonNode findCode(JsonNode items, String code) {
        for (JsonNode i : items) {
            if (code.equals(i.path("bookingCode").asText())) {
                return i;
            }
        }
        return null;
    }

    private int count(long id) {
        return jdbc.queryForObject("SELECT reschedule_count FROM appointment WHERE id = ?", Integer.class, id);
    }

    private String visitDate(long id) {
        return jdbc.queryForObject("SELECT visit_date::text FROM appointment WHERE id = ?", String.class, id);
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
