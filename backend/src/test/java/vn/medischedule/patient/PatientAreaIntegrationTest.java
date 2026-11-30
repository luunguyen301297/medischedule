package vn.medischedule.patient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.booking.service.BookingRateLimiter;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.storage.service.StorageService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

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
    private static final String SELF_PHONE = "0977000810";
    private static final String QA_ADMIN = "qa_admin_ph";
    private static final String CANCEL_KEY = "booking.cancel_before_hours";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookingRateLimiter limiter;
    /** File kết quả xét nghiệm không cần MinIO thật khi test (QA). */
    @MockBean StorageService storage;

    long workShiftId;
    /** QA: SĐT gốc của tài khoản benhnhan, đổi tạm sang SĐT test để đặt lịch cho bản thân. */
    String originalPatientPhone;
    long patientUserId;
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
        patientUserId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'benhnhan'", Long.class);
        originalPatientPhone = jdbc.queryForObject("SELECT phone FROM users WHERE id = ?", String.class, patientUserId);
        if (originalPatientPhone != null && originalPatientPhone.startsWith("09770008")) {
            originalPatientPhone = null; // lượt trước dừng giữa chừng
        }
        cleanUp();
        // Tài khoản mẫu V24 có mật khẩu ngẫu nhiên: dùng chung hash demo@123 của benhnhan để đăng nhập trên DB qa_*
        jdbc.update("UPDATE users SET password_hash = (SELECT password_hash FROM users WHERE username = 'benhnhan') "
                + "WHERE email = ?", MOCK_EMAIL);
        // Hai lịch "Sắp tới" của V24 có thể bị hủy tay khi thử trên cùng DB qa_*: đưa về trạng thái gốc
        jdbc.update("UPDATE appointment SET status = 'BOOKED', cancel_reason = NULL, cancelled_at = NULL "
                + "WHERE booking_code IN ('MAU24AAG', 'MAU24AAH')");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM appointment WHERE booker_phone LIKE ?", PHONE_LIKE);
        jdbc.update("DELETE FROM patient WHERE phone LIKE ?", PHONE_LIKE);
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", originalPatientPhone, patientUserId);
        jdbc.update("DELETE FROM users WHERE username = ?", QA_ADMIN);
        jdbc.update("DELETE FROM system_setting WHERE setting_key = ?", CANCEL_KEY);
        jdbc.update("INSERT INTO system_setting (setting_key, value, description) VALUES (?, '2', "
                + "'Hủy/đổi lịch trước giờ hẹn tối thiểu (giờ)')", CANCEL_KEY);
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
        // V26: mỗi tài khoản một hồ sơ, hồ sơ con của tài khoản mẫu tách thành hồ sơ độc lập
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE owner_user_id = ?", Long.class, owner))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM medical_record mr JOIN appointment a ON a.id = mr.appointment_id
                JOIN patient p ON p.id = a.patient_id
                WHERE p.owner_user_id = ? AND a.status = 'DONE' AND mr.signed_at IS NOT NULL
                """, Long.class, owner)).isGreaterThanOrEqualTo(3L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booked_by_user_id = ? "
                + "AND patient_id NOT IN (SELECT id FROM patient WHERE owner_user_id = ?)", Long.class, owner, owner))
                .isEqualTo(3L); // MAU24AAF, MAU24AAG (hồ sơ con cũ) + MAU24AAH
    }

    /** remove-patient-relatives: V26 bỏ cột relation, thêm appointment.patient_name, một hồ sơ / tài khoản. */
    @Test
    void migrationV26DropsRelationAndAddsPatientName() {
        assertThat(count("SELECT count(*) FROM information_schema.columns WHERE table_name = 'patient' "
                + "AND column_name = 'relation'")).isZero();
        assertThat(count("SELECT count(*) FROM information_schema.columns WHERE table_name = 'appointment' "
                + "AND column_name = 'patient_name'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM pg_indexes WHERE indexname = 'uq_patient_owner'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM pg_indexes WHERE indexname = 'uq_patient_owner_self'")).isZero();
        assertThat(count("SELECT count(*) FROM (SELECT owner_user_id FROM patient WHERE owner_user_id IS NOT NULL "
                + "GROUP BY owner_user_id HAVING count(*) > 1) d")).isZero();
        // Hồ sơ con cũ của tài khoản mẫu giữ SĐT và lịch hẹn, không còn gắn tài khoản
        assertThat(count("SELECT count(*) FROM patient p JOIN appointment a ON a.patient_id = p.id "
                + "WHERE p.full_name = 'Trần Minh Bé' AND p.owner_user_id IS NULL AND a.booking_code IN "
                + "('MAU24AAF', 'MAU24AAG')")).isEqualTo(2);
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

        // Lịch đặt hộ hiện trong danh sách với forSelf=false, có trong bộ lọc người khám, hủy được (AC-04b, AC-05, AC-14)
        JsonNode list = json.readTree(body(send(get("/api/patient/appointments"), token, null)));
        JsonNode mine = find(list.get("items"), code);
        assertThat(mine).isNotNull();
        assertThat(mine.get("forSelf").asBoolean()).isFalse();
        assertThat(mine.get("personKey").asText()).isEqualTo("p:" + mine.get("patientId").asLong());
        assertThat(mine.get("hasRecord").asBoolean()).isFalse();
        assertThat(mine.get("cancellable").asBoolean()).isTrue();
        assertThat(list.get("cancelBeforeHours").asInt()).isPositive();
        boolean inPeople = false;
        for (JsonNode p : list.get("people")) {
            inPeople |= mine.get("personKey").asText().equals(p.get("key").asText())
                    && !p.get("forSelf").asBoolean();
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

    // =====================================================================================================
    // QA (docs/tests/patient-history-test-plan.md) — bổ sung nhánh test dev chưa có. Mọi lệnh gọi qua HTTP.
    // =====================================================================================================

    /** TC-03, TC-04 (AC-02, AC-03): 6 endpoint × ẩn danh 401, ADMIN / DOCTOR / RECEPTIONIST / PHARMACIST 403. */
    @Test
    void qaAnonymous401AndEveryStaffRole403OnAllPatientEndpoints() throws Exception {
        jdbc.update("INSERT INTO users (email, username, password_hash, full_name, role_id) VALUES (?, ?, "
                + "(SELECT password_hash FROM users WHERE username = 'benhnhan'), 'QA Admin', "
                + "(SELECT id FROM roles WHERE code = 'ADMIN'))", "qa.admin.ph@example.com", QA_ADMIN);
        long aag = apptId("MAU24AAG");
        long aaa = apptId("MAU24AAA");
        List<Supplier<MockHttpServletRequestBuilder>> endpoints = List.of(
                () -> get("/api/patient/appointments"),
                () -> post("/api/patient/appointments/" + aag + "/cancel"),
                () -> get("/api/patient/profiles"),
                () -> get("/api/patient/records"),
                () -> get("/api/patient/records/" + aaa),
                () -> get("/api/patient/records/" + aaa + "/lab-orders/1/file"));
        for (var e : endpoints) {
            assertThat(send(e.get(), null, Map.of("reason", "x")).getStatus()).isEqualTo(401);
        }
        for (String staff : List.of(QA_ADMIN, "bacsi", "letan", "duocsi")) {
            String token = bearer(staff);
            for (var e : endpoints) {
                var res = send(e.get(), token, Map.of("reason", "x"));
                assertThat(res.getStatus()).as("%s %s", staff, body(res)).isEqualTo(403);
            }
        }
        assertThat(jdbc.queryForObject("SELECT status FROM appointment WHERE id = ?", String.class, aag))
                .isEqualTo("BOOKED");
    }

    /** TC-06/07/12/14/18/20 (AC-04, 05, 07, 08, 10, 11): tài khoản mẫu V24 thấy đúng 8 lịch của mình, đủ cờ. */
    @Test
    void qaSampleAccountSeesOnlyItsScopeWithRecordFlagsAndCardFields() throws Exception {
        JsonNode list = json.readTree(body(send(get("/api/patient/appointments"), mockToken(), null)));
        JsonNode items = list.get("items");
        Set<String> codes = new HashSet<>();
        items.forEach(i -> codes.add(i.get("bookingCode").asText()));
        assertThat(codes).containsExactlyInAnyOrder("MAU24AAA", "MAU24AAB", "MAU24AAC", "MAU24AAD", "MAU24AAE",
                "MAU24AAF", "MAU24AAG", "MAU24AAH");

        // Bộ lọc: "Bản thân" trước, rồi hồ sơ con cũ (nay độc lập) và người ngoài tài khoản, đều là đặt hộ
        long child = jdbc.queryForObject("SELECT patient_id FROM appointment WHERE booking_code = 'MAU24AAF'", Long.class);
        long other = jdbc.queryForObject("SELECT patient_id FROM appointment WHERE booking_code = 'MAU24AAH'", Long.class);
        List<String> keys = new ArrayList<>();
        list.get("people").forEach(p -> keys.add(p.get("key").asText()));
        assertThat(keys.get(0)).isEqualTo("self");
        assertThat(keys).containsExactlyInAnyOrder("self", "p:" + child, "p:" + other);
        assertThat(list.get("people").get(0).get("forSelf").asBoolean()).isTrue();
        assertThat(list.get("people").get(0).get("fullName").asText()).isEqualTo("Nguyễn Thị Mẫu");

        JsonNode aaa = find(items, "MAU24AAA");
        assertThat(aaa.get("hasRecord").asBoolean()).isTrue();
        assertThat(aaa.get("forSelf").asBoolean()).isTrue();
        assertThat(aaa.get("personKey").asText()).isEqualTo("self");
        assertThat(aaa.get("cancellable").asBoolean()).isFalse();
        assertThat(find(items, "MAU24AAB").get("hasRecord").asBoolean()).isTrue(); // lễ tân đặt (GĐ-10)
        assertThat(find(items, "MAU24AAC").get("hasRecord").asBoolean()).isTrue(); // vãng lai (GĐ-10)
        assertThat(find(items, "MAU24AAD").get("hasRecord").asBoolean()).isFalse(); // chưa ký
        JsonNode noShow = find(items, "MAU24AAE");
        assertThat(noShow.get("status").asText()).isEqualTo("NO_SHOW");
        assertThat(noShow.get("hasRecord").asBoolean()).isFalse();

        JsonNode cancelled = find(items, "MAU24AAF");
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("Bận việc đột xuất");
        assertThat(cancelled.get("cancelledAt").isNull()).isFalse();
        assertThat(cancelled.get("forSelf").asBoolean()).isFalse();
        assertThat(cancelled.get("personKey").asText()).isEqualTo("p:" + child);

        JsonNode unassigned = find(items, "MAU24AAG");
        assertThat(unassigned.get("doctorName").isNull()).isTrue();
        assertThat(unassigned.get("startAt").isNull()).isTrue();
        assertThat(unassigned.get("specialtyName").asText()).isNotBlank();
        assertThat(unassigned.get("workShiftStart").asText()).isNotBlank();
        assertThat(unassigned.get("cancellable").asBoolean()).isTrue();
        assertThat(unassigned.get("cancelDeadline").isNull()).isFalse();

        JsonNode bookedFor = find(items, "MAU24AAH");
        assertThat(bookedFor.get("forSelf").asBoolean()).isFalse();
        assertThat(bookedFor.get("personKey").asText()).isEqualTo("p:" + other);
        assertThat(bookedFor.get("hasRecord").asBoolean()).isFalse();
        for (String f : List.of("visitDate", "workShiftName", "status", "channel", "createdAt", "patientName",
                "patientId", "designated", "designationFee", "roomName", "queueNumber", "checkedInAt", "symptoms")) {
            assertThat(bookedFor.has(f)).as(f).isTrue();
        }
    }

    /** TC-24/26/27 (AC-13, AC-14): booked_by chỉ ghi cho bệnh nhân đặt web; lịch cũ không đánh dấu không hiện. */
    @Test
    void qaBookedByOnlyForPatientWebBookingsAndLegacyUnmarkedIsHidden() throws Exception {
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", SELF_PHONE, patientUserId);
        String token = bearer("benhnhan");
        String self = bookingCode(send(post("/api/bookings"), token, Map.of("date", tomorrow.toString(),
                "workShiftId", workShiftId, "symptoms", "Ho khan")));
        String other = bookOther(token);
        long specialtyId = jdbc.queryForObject("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 1", Long.class);
        Map<String, Object> guest = new LinkedHashMap<>(Map.of("date", tomorrow.toString(), "workShiftId", workShiftId,
                "specialtyId", specialtyId, "fullName", "Khách QA PH", "phone", "0977000820"));
        String guestCode = bookingCode(send(post("/api/public/bookings"), null, guest));
        Map<String, Object> staff = new LinkedHashMap<>(Map.of("date", tomorrow.toString(), "workShiftId", workShiftId,
                "phone", "0977000821", "newPatient", Map.of("fullName", "Khách Quầy PH", "gender", "Nữ")));
        String staffCode = bookingCode(send(post("/api/reception/appointments"), bearer("letan"), staff));

        assertThat(bookedBy(self)).isEqualTo(patientUserId);
        assertThat(bookedBy(other)).isEqualTo(patientUserId);
        assertThat(bookedBy(guestCode)).isNull();
        assertThat(bookedBy(staffCode)).isNull();

        JsonNode items = json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items");
        JsonNode mine = find(items, self);
        assertThat(mine.get("forSelf").asBoolean()).isTrue();
        assertThat(mine.get("personKey").asText()).isEqualTo("self");
        assertThat(mine.get("channel").asText()).isEqualTo("WEB");
        assertThat(mine.get("symptoms").asText()).isEqualTo("Ho khan");
        assertThat(find(items, other)).isNotNull();
        assertThat(find(items, guestCode)).isNull();
        assertThat(find(items, staffCode)).isNull();

        jdbc.update("UPDATE appointment SET booked_by_user_id = NULL WHERE booking_code = ?", other);
        items = json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items");
        assertThat(find(items, other)).as("GĐ-02: lịch đặt hộ trước V23 không hiện").isNull();
    }

    /** TC-10 (AC-06, GĐ-13): đã qua lấy 24 tháng; sắp tới lấy bất kể ngày. */
    @Test
    void qaPastWindowIs24MonthsButUpcomingAlwaysListed() throws Exception {
        String token = bearer("benhnhan");
        String old = bookOther(token);
        String recent = bookOther(token);
        LocalDate today = LocalDate.now(ZONE);
        jdbc.update("UPDATE appointment SET status = 'DONE', visit_date = ? WHERE booking_code = ?",
                today.minusMonths(25), old);
        jdbc.update("UPDATE appointment SET status = 'NO_SHOW', visit_date = ? WHERE booking_code = ?",
                today.minusMonths(23), recent);
        JsonNode items = json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items");
        assertThat(find(items, old)).isNull();
        assertThat(find(items, recent)).isNotNull();
        jdbc.update("UPDATE appointment SET status = 'BOOKED' WHERE booking_code = ?", old);
        items = json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items");
        assertThat(find(items, old)).as("BOOKED cũ vẫn ở Sắp tới").isNotNull();
    }

    /** TC-30/32/41 + commit vá 6501043 (AC-16, AC-19): độ dài lý do, setting, mặc định 2 giờ, lịch cũ thiếu giờ. */
    @Test
    void qaCancelReasonLengthTooLateSettingDefaultAndLegacyRowWithoutTime() throws Exception {
        String token = bearer("benhnhan");
        String code = bookOther(token);
        long id = apptId(code);
        var tooLong = send(post(cancelUrl(id)), token, Map.of("reason", "x".repeat(201)));
        assertThat(tooLong.getStatus()).isEqualTo(400);
        assertThat(json.readTree(body(tooLong)).get("fields").has("reason")).isTrue();
        assertThat(send(post(cancelUrl(id)), token, Map.of()).getStatus()).isEqualTo(400);

        jdbc.update("UPDATE system_setting SET value = '500' WHERE setting_key = ?", CANCEL_KEY);
        var late = send(post(cancelUrl(id)), token, Map.of("reason", "Bận"));
        assertThat(late.getStatus()).isEqualTo(409);
        JsonNode err = json.readTree(body(late));
        assertThat(err.get("code").asText()).isEqualTo("CANCEL_TOO_LATE");
        assertThat(err.get("message").asText()).isEqualTo("Chỉ hủy được trước giờ hẹn 500 giờ. Vui lòng gọi phòng khám.");
        JsonNode list = json.readTree(body(send(get("/api/patient/appointments"), token, null)));
        assertThat(list.get("cancelBeforeHours").asInt()).isEqualTo(500);
        assertThat(find(list.get("items"), code).get("cancellable").asBoolean()).isFalse();
        assertThat(status(code)).isEqualTo("BOOKED");

        jdbc.update("DELETE FROM system_setting WHERE setting_key = ?", CANCEL_KEY);
        list = json.readTree(body(send(get("/api/patient/appointments"), token, null)));
        assertThat(list.get("cancelBeforeHours").asInt()).isEqualTo(2);
        assertThat(find(list.get("items"), code).get("cancellable").asBoolean()).isTrue();

        // Lịch cũ BOOKED không có giờ hẹn lẫn buổi: 409 CANCEL_TOO_LATE, không 500; danh sách vẫn 200
        jdbc.update("UPDATE appointment SET start_at = NULL, work_shift_id = NULL WHERE id = ?", id);
        var legacy = send(post(cancelUrl(id)), token, Map.of("reason", "Bận"));
        assertThat(legacy.getStatus()).as(body(legacy)).isEqualTo(409);
        assertThat(body(legacy)).contains("CANCEL_TOO_LATE");
        var legacyList = send(get("/api/patient/appointments"), token, null);
        assertThat(legacyList.getStatus()).isEqualTo(200);
        assertThat(find(json.readTree(body(legacyList)).get("items"), code).get("cancellable").asBoolean()).isFalse();

        // 200 ký tự là biên hợp lệ
        long second = apptId(bookOther(token));
        var ok = send(post(cancelUrl(second)), token, Map.of("reason", "y".repeat(200)));
        assertThat(ok.getStatus()).as(body(ok)).isEqualTo(200);
    }

    /** TC-28/89 (AC-15, GĐ-05): hủy trả lại suất lịch chờ của SĐT; lễ tân thấy lịch đã hủy kèm lý do. */
    @Test
    void qaPatientCancelFreesPendingLimitAndReceptionListShowsIt() throws Exception {
        String token = bearer("benhnhan");
        String first = bookOther(token);
        bookOther(token);
        var third = send(post("/api/bookings"), token, otherBody());
        assertThat(third.getStatus()).isEqualTo(409);
        assertThat(body(third)).contains("TOO_MANY_PENDING");

        var cancel = send(post(cancelUrl(apptId(first))), token, Map.of("reason", "Đã khỏi bệnh"));
        assertThat(cancel.getStatus()).as(body(cancel)).isEqualTo(200);
        assertThat(send(post("/api/bookings"), token, otherBody()).getStatus()).isEqualTo(201);

        JsonNode page = json.readTree(body(send(get("/api/reception/appointments").param("from", tomorrow.toString())
                .param("to", tomorrow.toString()).param("q", first), bearer("letan"), null)));
        JsonNode row = page.get("content").get(0);
        assertThat(row.get("bookingCode").asText()).isEqualTo(first);
        assertThat(row.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(row.get("cancelReason").asText()).isEqualTo("Đã khỏi bệnh");
    }

    /** TC-35/38/43 (AC-17, AC-18, AC-20) + hồi quy hủy của lễ tân ghi cancelled_at. */
    @Test
    void qaStatusChangedByReceptionGives409AndForeignAppointmentsGiveSame404() throws Exception {
        String token = bearer("benhnhan");
        String letan = bearer("letan");
        long a = apptId(bookOther(token));
        var rc = send(post("/api/reception/appointments/" + a + "/cancel"), letan, Map.of("reason", "Khách gọi hủy"));
        assertThat(rc.getStatus()).isEqualTo(200);
        var late = send(post(cancelUrl(a)), token, Map.of("reason", "Bận"));
        assertThat(late.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(late)).get("message").asText()).startsWith("Lịch đã thay đổi trạng thái");
        Map<String, Object> row = jdbc.queryForMap("SELECT cancel_reason, cancelled_at FROM appointment WHERE id = ?", a);
        assertThat(row.get("cancel_reason")).isEqualTo("Khách gọi hủy");
        assertThat(row.get("cancelled_at")).isNotNull();

        long b = apptId(bookOther(token));
        jdbc.update("UPDATE appointment SET status = 'CHECKED_IN' WHERE id = ?", b); // check-in thật chỉ làm được hôm nay
        assertThat(send(post(cancelUrl(b)), token, Map.of("reason", "Bận")).getStatus()).isEqualTo(409);
        assertThat(find(json.readTree(body(send(get("/api/patient/appointments"), token, null))).get("items"),
                bookingCodeOf(b)).get("cancellable").asBoolean()).isFalse();

        // Tài khoản khác: lịch NO_SHOW / BOOKED của tài khoản mẫu, id không tồn tại → cùng 404, không lộ 409
        String missing = body(send(post(cancelUrl(999_999_999L)), token, Map.of("reason", "x")));
        assertThat(missing).contains("APPOINTMENT_NOT_FOUND");
        for (String foreign : List.of("MAU24AAE", "MAU24AAH")) {
            var res = send(post(cancelUrl(apptId(foreign))), token, Map.of("reason", "x"));
            assertThat(res.getStatus()).isEqualTo(404);
            assertThat(body(res)).isEqualTo(missing);
        }
        assertThat(body(send(post(cancelUrl(b)), mockToken(), Map.of("reason", "x")))).isEqualTo(missing);
        assertThat(status("MAU24AAH")).isEqualTo("BOOKED");
    }

    /** TC-44 (AC-20): bệnh nhân và lễ tân hủy cùng lúc — đúng một bên thắng, bên kia 409, dữ liệu nhất quán. */
    @Test
    void qaConcurrentPatientAndReceptionCancelOnlyOneWins() throws Exception {
        String token = bearer("benhnhan");
        String letan = bearer("letan");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                long id = apptId(bookOther(token));
                CountDownLatch go = new CountDownLatch(1);
                Callable<Integer> patient = () -> {
                    go.await();
                    return send(post(cancelUrl(id)), token, Map.of("reason", "BN hủy")).getStatus();
                };
                Callable<Integer> reception = () -> {
                    go.await();
                    return send(post("/api/reception/appointments/" + id + "/cancel"), letan, Map.of("reason", "LT hủy"))
                            .getStatus();
                };
                Future<Integer> p = pool.submit(patient);
                Future<Integer> r = pool.submit(reception);
                go.countDown();
                List<Integer> codes = List.of(p.get(), r.get());
                assertThat(codes).as("vòng %d", round).containsExactlyInAnyOrder(200, 409);
                String reason = jdbc.queryForObject("SELECT cancel_reason FROM appointment WHERE id = ?", String.class, id);
                assertThat(reason).isEqualTo(p.get() == 200 ? "BN hủy" : "LT hủy");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** TC-46/47/49/50/54/55/57 (AC-21 … AC-26): lịch sử tài khoản mẫu, bộ đếm, một hồ sơ / tài khoản. */
    @Test
    void qaSampleHistoryCountsProfilesAndOwnership() throws Exception {
        String token = mockToken();
        JsonNode profiles = json.readTree(body(send(get("/api/patient/profiles"), token, null)));
        assertThat(profiles).hasSize(1); // mỗi tài khoản một hồ sơ (V26)
        assertThat(profiles.get(0).has("relation")).isFalse();

        JsonNode h = json.readTree(body(send(get("/api/patient/records"), token, null)));
        JsonNode profile = h.get("profile");
        assertThat(profile.get("id").asLong()).isEqualTo(profiles.get(0).get("id").asLong());
        assertThat(profile.has("relation")).isFalse();
        assertThat(profile.get("allergyNote").asText()).contains("Penicillin");
        assertThat(profile.get("bhytExpired").asBoolean()).isFalse();
        assertThat(profile.get("bhytRate").asInt()).isEqualTo(80);
        assertThat(h.get("visitCount").asInt()).isEqualTo(3);
        JsonNode visits = h.get("visits");
        assertThat(visits).hasSize(3);
        assertThat(visits.get(0).get("appointmentId").asLong()).isEqualTo(apptId("MAU24AAC"));
        assertThat(visits.get(1).get("appointmentId").asLong()).isEqualTo(apptId("MAU24AAB"));
        assertThat(visits.get(2).get("appointmentId").asLong()).isEqualTo(apptId("MAU24AAA"));
        assertThat(h.get("lastVisitDate").asText()).isEqualTo(visits.get(0).get("visitDate").asText());
        JsonNode aaa = visits.get(2);
        assertThat(aaa.get("labCount").asInt()).as("không tính chỉ định đã hủy").isEqualTo(3);
        assertThat(aaa.get("rxItemCount").asInt()).isEqualTo(3);
        assertThat(aaa.get("rxStatus").asText()).isEqualTo("DISPENSED");
        assertThat(aaa.get("icd10Code").asText()).isEqualTo("J20.9");
        assertThat(aaa.get("specialtyId").isNull()).isFalse();
        assertThat(visits.get(1).get("rxStatus").asText()).isEqualTo("SIGNED");
        assertThat(visits.get(0).get("labCount").asInt()).isZero();
        assertThat(visits.get(0).get("rxStatus").isNull()).isTrue();
        assertThat(visits.get(0).get("followUpDate").isNull()).isFalse();

        // Không còn chọn hồ sơ theo patientId: tham số bị bỏ qua, luôn trả hồ sơ của chính tài khoản
        long child = jdbc.queryForObject("SELECT patient_id FROM appointment WHERE booking_code = 'MAU24AAF'", Long.class);
        long selfOfMock = profiles.get(0).get("id").asLong();
        JsonNode ch = json.readTree(body(send(get("/api/patient/records").param("patientId", String.valueOf(child)),
                token, null)));
        assertThat(ch.get("profile").get("id").asLong()).isEqualTo(selfOfMock);
        assertThat(ch.get("visitCount").asInt()).isEqualTo(3);
        var foreign = send(get("/api/patient/records").param("patientId", String.valueOf(selfOfMock)), bearer("benhnhan"),
                null);
        assertThat(foreign.getStatus()).isEqualTo(200);
        JsonNode fp = json.readTree(body(foreign)).get("profile");
        assertThat(fp.isNull() || fp.get("id").asLong() != selfOfMock).as("không lộ hồ sơ tài khoản khác").isTrue();

        // Bệnh án chưa ký không hiện; ký xong thì hiện (AC-24)
        long aad = apptId("MAU24AAD");
        try {
            jdbc.update("UPDATE medical_record SET signed_at = now() WHERE appointment_id = ?", aad);
            JsonNode signed = json.readTree(body(send(get("/api/patient/records"), token, null)));
            assertThat(signed.get("visitCount").asInt()).isEqualTo(4);
        } finally {
            jdbc.update("UPDATE medical_record SET signed_at = NULL WHERE appointment_id = ?", aad);
        }
    }

    /** TC-59/62/65/67/74/76/77/79/82 (AC-27 … AC-36): chi tiết hồ sơ khám qua HTTP, không @Transactional. */
    @Test
    void qaSampleRecordDetailLabsPrescriptionFollowUpAndNotFound() throws Exception {
        String token = mockToken();
        long aaa = apptId("MAU24AAA");
        var res = send(get("/api/patient/records/" + aaa), token, null);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        assertThat(body(res)).doesNotContain("lab-results/");
        JsonNode d = json.readTree(body(res));
        assertThat(d.get("signedAt").isNull()).isFalse();
        assertThat(d.get("visit").get("bookingCode").asText()).isEqualTo("MAU24AAA");
        assertThat(d.get("patient").get("patientCode").asText()).startsWith("BN");
        assertThat(d.get("vitals").get("bp").asText()).isEqualTo("120/80");
        assertThat(d.get("vitals").get("pulse").asText()).isEqualTo("92");
        assertThat(d.get("icd10Code").asText()).isEqualTo("J20.9");
        assertThat(d.get("advice").asText()).isNotBlank();

        JsonNode labs = d.get("labOrders");
        assertThat(labs).hasSize(3);
        Map<String, String> flags = new LinkedHashMap<>();
        int withFile = 0;
        for (JsonNode lab : labs) {
            assertThat(lab.get("status").asText()).isEqualTo("DONE");
            assertThat(lab.get("serviceName").asText()).isNotBlank();
            withFile += lab.get("hasFile").asBoolean() ? 1 : 0;
            lab.get("values").forEach(v -> flags.put(v.get("code").asText(),
                    v.get("flag").isNull() ? null : v.get("flag").asText()));
        }
        assertThat(withFile).isEqualTo(1);
        assertThat(flags).containsEntry("WBC", "HIGH").containsEntry("HGB", "NORMAL").containsEntry("PLT", "LOW")
                .containsEntry("Nhóm máu", null).containsEntry("CRP", "HIGH").containsEntry("Glucose", "NORMAL");

        JsonNode rx = d.get("prescription");
        assertThat(rx.get("status").asText()).isEqualTo("DISPENSED");
        assertThat(rx.get("dispensedAt").isNull()).isFalse();
        assertThat(rx.get("nationalRxCode").asText()).isEqualTo("MAU24RX0001");
        assertThat(rx.get("items")).hasSize(3);
        boolean approvedShowsSubstitute = false;
        for (JsonNode line : rx.get("items")) {
            approvedShowsSubstitute |= "Moxilen 500mg".equals(line.get("drugName").asText())
                    && line.get("substituted").asBoolean() && "Viên nang".equals(line.get("unit").asText());
        }
        assertThat(approvedShowsSubstitute).isTrue();
        assertThat(d.get("followUp").get("canBook").asBoolean()).as("ngày tái khám đã qua").isFalse();

        JsonNode aab = json.readTree(body(send(get("/api/patient/records/" + apptId("MAU24AAB")), token, null)));
        assertThat(aab.get("labOrders")).isEmpty();
        assertThat(aab.get("vitals").get("temp").isNull()).isTrue();
        assertThat(aab.get("prescription").get("status").asText()).isEqualTo("SIGNED");
        boolean pendingShowsOriginal = false;
        for (JsonNode line : aab.get("prescription").get("items")) {
            pendingShowsOriginal |= "Acetylcystein 200mg".equals(line.get("drugName").asText())
                    && !line.get("substituted").asBoolean();
        }
        assertThat(pendingShowsOriginal).isTrue();
        assertThat(aab.get("followUp").isNull()).isTrue();

        long aac = apptId("MAU24AAC");
        JsonNode c = json.readTree(body(send(get("/api/patient/records/" + aac), token, null)));
        assertThat(c.get("prescription").isNull()).isTrue();
        assertThat(c.get("advice").isNull()).isTrue();
        assertThat(c.get("labOrders")).isEmpty();
        assertThat(c.get("vitals").get("bp").isNull()).isTrue();
        assertThat(c.get("followUp").get("canBook").asBoolean()).isTrue();
        assertThat(c.get("followUp").get("bookingCode").isNull()).isTrue();

        // Tái khám: lịch BOOKED cùng ngày của hồ sơ khác trong tài khoản không tính; của chính hồ sơ thì hiện mã (AC-34)
        long aag = apptId("MAU24AAG");
        Map<String, Object> keep = jdbc.queryForMap("SELECT mr.follow_up_date, a.patient_id FROM medical_record mr, "
                + "appointment a WHERE mr.appointment_id = ? AND a.id = ?", aac, aag);
        try {
            jdbc.update("UPDATE medical_record SET follow_up_date = (SELECT visit_date FROM appointment WHERE id = ?) "
                    + "WHERE appointment_id = ?", aag, aac);
            JsonNode otherProfile = json.readTree(body(send(get("/api/patient/records/" + aac), token, null)));
            assertThat(otherProfile.get("followUp").get("bookingCode").isNull()).isTrue();
            assertThat(otherProfile.get("followUp").get("canBook").asBoolean()).isTrue();
            jdbc.update("UPDATE appointment SET patient_id = (SELECT patient_id FROM appointment WHERE id = ?) "
                    + "WHERE id = ?", aac, aag);
            JsonNode same = json.readTree(body(send(get("/api/patient/records/" + aac), token, null)));
            assertThat(same.get("followUp").get("bookingCode").asText()).isEqualTo("MAU24AAG");
            assertThat(same.get("followUp").get("canBook").asBoolean()).isFalse();
        } finally {
            jdbc.update("UPDATE appointment SET patient_id = ? WHERE id = ?", keep.get("patient_id"), aag);
            jdbc.update("UPDATE medical_record SET follow_up_date = ? WHERE appointment_id = ?",
                    keep.get("follow_up_date"), aac);
        }

        // Không tìm thấy: chưa ký, không có bệnh án, không tồn tại, tài khoản khác — cùng body (AC-35)
        String missing = body(send(get("/api/patient/records/999999999"), token, null));
        assertThat(missing).contains("RECORD_NOT_FOUND").contains("Không tìm thấy hồ sơ khám");
        for (var r : List.of(send(get("/api/patient/records/" + apptId("MAU24AAD")), token, null),
                send(get("/api/patient/records/" + aag), token, null),
                send(get("/api/patient/records/" + aaa), bearer("benhnhan"), null))) {
            assertThat(r.getStatus()).isEqualTo(404);
            assertThat(body(r)).isEqualTo(missing);
        }
        // Chỉ đọc (AC-36)
        assertThat(send(put("/api/patient/records/" + aaa), token, Map.of("diagnosis", "x")).getStatus())
                .isIn(404, 405);
        assertThat(jdbc.queryForObject("SELECT diagnosis FROM medical_record WHERE appointment_id = ?", String.class, aaa))
                .isEqualTo("Viêm phế quản cấp");
    }

    /** TC-69/70/71 (AC-31, TL Action Item 2): header an toàn, loại file, quyền truy cập. */
    @Test
    void qaLabFileHeadersTypesAndAccess() throws Exception {
        String token = mockToken();
        long aaa = apptId("MAU24AAA");
        long xray = jdbc.queryForObject("SELECT id FROM lab_order WHERE appointment_id = ? AND result_file_key IS NOT NULL",
                Long.class, aaa);
        long noFile = jdbc.queryForObject("SELECT id FROM lab_order WHERE appointment_id = ? AND result_file_key IS NULL "
                + "AND status = 'DONE' ORDER BY id LIMIT 1", Long.class, aaa);
        long cancelled = jdbc.queryForObject("SELECT id FROM lab_order WHERE appointment_id = ? AND status = 'CANCELLED'",
                Long.class, aaa);
        String url = "/api/patient/records/" + aaa + "/lab-orders/" + xray + "/file";
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};

        when(storage.read(anyString())).thenReturn(new StorageService.StoredObject(png, "image/png"));
        var res = send(get(url), token, null);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsByteArray()).isEqualTo(png);
        assertThat(res.getContentType()).isEqualTo("image/png");
        assertThat(res.getHeader(HttpHeaders.CONTENT_DISPOSITION)).startsWith("inline");
        assertThat(res.getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store").contains("private");
        assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");

        when(storage.read(anyString())).thenReturn(new StorageService.StoredObject(png, "application/pdf"));
        assertThat(send(get(url), token, null).getHeader(HttpHeaders.CONTENT_DISPOSITION)).startsWith("inline");

        for (String unsafe : List.of("text/html; charset=utf-8", "image/svg+xml")) {
            when(storage.read(anyString())).thenReturn(new StorageService.StoredObject(png, unsafe));
            var r = send(get(url), token, null);
            assertThat(r.getStatus()).isEqualTo(200);
            assertThat(r.getContentType()).as(unsafe).isEqualTo("application/octet-stream");
            assertThat(r.getHeader(HttpHeaders.CONTENT_DISPOSITION)).startsWith("attachment");
            assertThat(r.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        }

        when(storage.read(anyString())).thenThrow(ApiException.notFound("FILE_NOT_FOUND", "Không tìm thấy file"));
        assertThat(body(send(get(url), token, null))).contains("FILE_NOT_FOUND");
        for (long lab : List.of(noFile, cancelled)) {
            var r = send(get("/api/patient/records/" + aaa + "/lab-orders/" + lab + "/file"), token, null);
            assertThat(r.getStatus()).isEqualTo(404);
            assertThat(body(r)).contains("FILE_NOT_FOUND");
        }
        var wrongVisit = send(get("/api/patient/records/" + apptId("MAU24AAB") + "/lab-orders/" + xray + "/file"),
                token, null);
        assertThat(wrongVisit.getStatus()).isEqualTo(404);
        assertThat(body(wrongVisit)).contains("FILE_NOT_FOUND");
        var unsigned = send(get("/api/patient/records/" + apptId("MAU24AAD") + "/lab-orders/" + xray + "/file"),
                token, null);
        assertThat(body(unsigned)).contains("RECORD_NOT_FOUND");
        var foreign = send(get(url), bearer("benhnhan"), null);
        assertThat(foreign.getStatus()).isEqualTo(404);
        assertThat(body(foreign)).contains("RECORD_NOT_FOUND");
        assertThat(send(get(url), null, null).getStatus()).isEqualTo(401);
    }

    /** TC-84/85 (AC-38): dữ liệu mẫu đủ loại và chạy lại V24 không sinh trùng. */
    @Test
    void qaMigrationV24SampleIsCompleteAndIdempotent() throws Exception {
        long owner = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MOCK_EMAIL);
        String mau = "SELECT count(*) FROM appointment WHERE booking_code LIKE 'MAU24%' AND ";
        assertThat(count(mau + "status = 'NO_SHOW'")).isEqualTo(1);
        assertThat(count(mau + "status = 'CANCELLED' AND cancel_reason IS NOT NULL AND cancelled_at IS NOT NULL"))
                .isEqualTo(1);
        assertThat(count(mau + "status = 'BOOKED'")).isEqualTo(2);
        assertThat(count(mau + "status = 'BOOKED' AND doctor_id IS NULL")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM appointment a JOIN medical_record mr ON mr.appointment_id = a.id "
                + "WHERE a.booking_code LIKE 'MAU24%' AND a.status = 'DONE' AND mr.signed_at IS NULL")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM prescription_item pi JOIN prescription rx ON rx.id = pi.prescription_id "
                + "WHERE rx.national_rx_code LIKE 'MAU24%' AND pi.substitute_status = 'APPROVED'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM lab_order lo JOIN appointment a ON a.id = lo.appointment_id "
                + "WHERE a.booking_code LIKE 'MAU24%' AND lo.result_file_key IS NOT NULL")).isEqualTo(1);

        String counts = """
                SELECT (SELECT count(*) FROM users) || '/' || (SELECT count(*) FROM patient) || '/' ||
                       (SELECT count(*) FROM appointment) || '/' || (SELECT count(*) FROM medical_record) || '/' ||
                       (SELECT count(*) FROM lab_order) || '/' || (SELECT count(*) FROM prescription) || '/' ||
                       (SELECT count(*) FROM prescription_item) || '/' || (SELECT count(*) FROM drug) || '/' ||
                       (SELECT count(*) FROM shift)
                """;
        String before = jdbc.queryForObject(counts, String.class);
        String script = new String(new ClassPathResource("db/migration/V24__patient_history_mock.sql").getInputStream()
                .readAllBytes(), StandardCharsets.UTF_8);
        jdbc.execute(script);
        assertThat(jdbc.queryForObject(counts, String.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MOCK_EMAIL)).isEqualTo(owner);
    }

    // =====================================================================================================
    // remove-patient-relatives: đặt hộ không SĐT, một hồ sơ / tài khoản
    // =====================================================================================================

    /** Đặt hộ không SĐT: lịch chưa có hồ sơ, ghi họ tên, SĐT liên lạc = SĐT tài khoản; hiện trong danh sách, hủy được. */
    @Test
    void bookForOtherWithoutPhoneHasNoProfileShowsByNameAndCanBeCancelled() throws Exception {
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", SELF_PHONE, patientUserId);
        String token = bearer("benhnhan");
        long patientsBefore = count("SELECT count(*) FROM patient");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("date", tomorrow.toString());
        body.put("workShiftId", workShiftId);
        body.put("other", Map.of("fullName", "  Bé   Không Số ", "phone", ""));
        String code = bookingCode(send(post("/api/bookings"), token, body));
        Map<String, Object> other2 = new LinkedHashMap<>(body);
        other2.put("other", Map.of("fullName", "bé không số")); // bỏ hẳn field phone, cùng người (khác hoa/thường)
        String code2 = bookingCode(send(post("/api/bookings"), token, other2));

        Map<String, Object> row = jdbc.queryForMap("SELECT patient_id, patient_name, booker_phone, booked_by_user_id "
                + "FROM appointment WHERE booking_code = ?", code);
        assertThat(row.get("patient_id")).isNull();
        assertThat(row.get("patient_name")).isEqualTo("Bé   Không Số");
        assertThat(row.get("booker_phone")).isEqualTo(SELF_PHONE);
        assertThat(((Number) row.get("booked_by_user_id")).longValue()).isEqualTo(patientUserId);
        assertThat(count("SELECT count(*) FROM patient")).as("không tạo hồ sơ").isEqualTo(patientsBefore);

        JsonNode list = json.readTree(body(send(get("/api/patient/appointments"), token, null)));
        JsonNode mine = find(list.get("items"), code);
        assertThat(mine).isNotNull();
        assertThat(mine.get("patientId").isNull()).isTrue();
        assertThat(mine.get("patientName").asText()).isEqualTo("Bé   Không Số");
        assertThat(mine.get("forSelf").asBoolean()).isFalse();
        assertThat(mine.get("personKey").asText()).isEqualTo("n:bé không số");
        assertThat(mine.get("hasRecord").asBoolean()).isFalse();
        assertThat(mine.get("cancellable").asBoolean()).isTrue();
        assertThat(find(list.get("items"), code2).get("personKey").asText()).isEqualTo("n:bé không số");
        int sameKey = 0;
        for (JsonNode p : list.get("people")) {
            if ("n:bé không số".equals(p.get("key").asText())) {
                sameKey++;
                assertThat(p.get("forSelf").asBoolean()).isFalse();
            }
        }
        assertThat(sameKey).as("hai lịch cùng người gộp một mục lọc").isEqualTo(1);

        var cancel = send(post(cancelUrl(apptId(code))), token, Map.of("reason", "Bé đã khỏi"));
        assertThat(cancel.getStatus()).as(body(cancel)).isEqualTo(200);
        assertThat(json.readTree(body(cancel)).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(status(code)).isEqualTo("CANCELLED");

        // Lễ tân tìm thấy lịch chưa có hồ sơ theo họ tên đã ghi: patientId null, patientName = họ tên
        JsonNode page = json.readTree(body(send(get("/api/reception/appointments").param("from", tomorrow.toString())
                .param("to", tomorrow.toString()).param("q", code2), bearer("letan"), null)));
        JsonNode r = page.get("content").get(0);
        assertThat(r.get("bookingCode").asText()).isEqualTo(code2);
        assertThat(r.get("patientId").isNull()).isTrue();
        assertThat(r.get("patientName").asText()).isEqualTo("bé không số");
        JsonNode byName = json.readTree(body(send(get("/api/reception/appointments").param("from", tomorrow.toString())
                .param("to", tomorrow.toString()).param("q", "không số"), bearer("letan"), null)));
        assertThat(find(byName.get("content"), code2)).as("tìm theo họ tên ghi trên lịch").isNotNull();
    }

    /** Đặt hộ không SĐT khi tài khoản chưa có SĐT → 400 PHONE_REQUIRED; SĐT người khám sai định dạng → 400. */
    @Test
    void bookForOtherWithoutPhoneNeedsAccountPhoneAndInvalidPhoneIs400() throws Exception {
        jdbc.update("UPDATE users SET phone = NULL WHERE id = ?", patientUserId);
        String token = bearer("benhnhan");
        long before = count("SELECT count(*) FROM appointment");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("date", tomorrow.toString());
        body.put("workShiftId", workShiftId);
        body.put("other", Map.of("fullName", "Bé Không Số", "phone", ""));
        var noPhone = send(post("/api/bookings"), token, body);
        assertThat(noPhone.getStatus()).as(body(noPhone)).isEqualTo(400);
        assertThat(json.readTree(body(noPhone)).get("code").asText()).isEqualTo("PHONE_REQUIRED");

        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", SELF_PHONE, patientUserId);
        for (String bad : List.of("12345", "0977ab0801", "09770008011")) {
            body.put("other", Map.of("fullName", "Bé Sai Số", "phone", bad));
            var res = send(post("/api/bookings"), token, body);
            assertThat(res.getStatus()).as(bad + " " + body(res)).isEqualTo(400);
            assertThat(body(res)).contains("Số điện thoại gồm 10 số");
        }
        assertThat(count("SELECT count(*) FROM appointment")).isEqualTo(before);
    }

    /** Admin tạo hồ sơ thứ hai cho tài khoản đã có hồ sơ → 409 PROFILE_EXISTS, không tạo thêm. */
    @Test
    void adminCreatingSecondProfileForAccountIsProfileExists() throws Exception {
        jdbc.update("INSERT INTO users (email, username, password_hash, full_name, role_id) VALUES (?, ?, "
                + "(SELECT password_hash FROM users WHERE username = 'benhnhan'), 'QA Admin', "
                + "(SELECT id FROM roles WHERE code = 'ADMIN'))", "qa.admin.ph@example.com", QA_ADMIN);
        long owner = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MOCK_EMAIL);
        long before = count("SELECT count(*) FROM patient WHERE owner_user_id = " + owner);
        assertThat(before).isEqualTo(1);

        var res = send(post("/api/admin/patients"), bearer(QA_ADMIN), Map.of("ownerUserId", owner,
                "fullName", "Hồ Sơ Thứ Hai", "phone", "0977000830"));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(409);
        assertThat(json.readTree(body(res)).get("code").asText()).isEqualTo("PROFILE_EXISTS");
        assertThat(count("SELECT count(*) FROM patient WHERE owner_user_id = " + owner)).isEqualTo(before);
        assertThat(count("SELECT count(*) FROM patient WHERE phone = '0977000830'")).isZero();
    }

    // ---------- Hỗ trợ (QA) ----------

    private String mockToken() throws Exception {
        return bearer(MOCK_EMAIL);
    }

    private Map<String, Object> otherBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("date", tomorrow.toString());
        body.put("workShiftId", workShiftId);
        body.put("other", Map.of("fullName", "Người Được Đặt Hộ", "phone", OTHER_PHONE));
        return body;
    }

    private String bookOther(String token) throws Exception {
        return bookingCode(send(post("/api/bookings"), token, otherBody()));
    }

    private String bookingCode(MockHttpServletResponse res) throws Exception {
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        return json.readTree(body(res)).get("bookingCode").asText();
    }

    private long apptId(String code) {
        return jdbc.queryForObject("SELECT id FROM appointment WHERE booking_code = ?", Long.class, code);
    }

    private String bookingCodeOf(long id) {
        return jdbc.queryForObject("SELECT booking_code FROM appointment WHERE id = ?", String.class, id);
    }

    private String status(String code) {
        return jdbc.queryForObject("SELECT status FROM appointment WHERE booking_code = ?", String.class, code);
    }

    private Long bookedBy(String code) {
        return jdbc.queryForObject("SELECT booked_by_user_id FROM appointment WHERE booking_code = ?", Long.class, code);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private static String cancelUrl(long id) {
        return "/api/patient/appointments/" + id + "/cancel";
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
