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
import java.time.LocalTime;
import java.time.OffsetDateTime;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Tích hợp đặt lịch từ trang chủ (web-booking): khách POST /api/public/bookings, bệnh nhân POST /api/bookings, qua HTTP
 * trên DB qa_*. Không đặt @Transactional trên lớp. Mỗi test dùng IP riêng và xóa bộ đếm rate limit để không dính nhau.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WebBookingIntegrationTest {

    private static final String DEMO_PASSWORD = "demo@123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Mọi SĐT của test có dạng 09770007xx để dọn một lần. */
    private static final String PHONE_LIKE = "09770007__";
    private static final String ACCOUNT_PHONE = "0977000770";
    private static final String OTHER_PHONE = "0977000771";
    private static final String GUEST_PHONE = "0977000772";
    private static final String STAFF_PHONE = "0977000790";
    private static final AtomicInteger IP_SEQ = new AtomicInteger(1);
    /** Tên dễ nhận ra, cùng kiểu AppointmentIntegrationTest. */
    private static final String ROOM = "QA-WEB-01";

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
    String ip;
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
        ip = "10.77.0." + IP_SEQ.getAndIncrement();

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
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                tomorrow, workShiftId, doctorUserId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM appointment WHERE booker_phone LIKE ? OR doctor_id = ? "
                + "OR patient_id IN (SELECT id FROM patient WHERE owner_user_id = ?)", PHONE_LIKE, staffId, patientUserId);
        jdbc.update("DELETE FROM patient WHERE phone LIKE ? OR owner_user_id = ?", PHONE_LIKE, patientUserId);
        jdbc.update("DELETE FROM shift WHERE doctor_id = ? AND work_date >= ?", staffId, tomorrow.minusDays(1));
        jdbc.update("DELETE FROM work_assignment WHERE user_id = ? AND work_date = ?", doctorUserId, tomorrow);
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", originalPatientPhone, patientUserId);
    }

    // ---------- Migration V21 ----------

    @Test
    void migrationV21AddsWebChannelAndSymptomsColumn() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version = '21' AND success",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT character_maximum_length FROM information_schema.columns "
                + "WHERE table_name = 'appointment' AND column_name = 'symptoms'", Integer.class)).isEqualTo(500);
        assertThat(jdbc.queryForObject("SELECT is_nullable FROM information_schema.columns "
                + "WHERE table_name = 'appointment' AND column_name = 'symptoms'", String.class)).isEqualTo("YES");
        assertThat(jdbc.queryForObject("SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                + "WHERE conname = 'ck_appointment_channel'", String.class)).contains("'WEB'", "'GUEST'", "'STAFF'");
    }

    // ---------- Khách ----------

    @Test
    void guestBooksWithoutDoctorThenReceptionSeesChannelAndSymptoms() throws Exception {
        var res = guest(guestBody("Khách QA", GUEST_PHONE, null, "  Đau đầu  "));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode row = json.readTree(body(res));
        // Response gọn, không lộ id hồ sơ / tên nhân viên
        Set<String> keys = new HashSet<>();
        row.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("bookingCode", "visitDate", "workShiftName", "workShiftStart",
                "workShiftEnd", "startAt", "doctorName", "specialtyName", "patientName", "phone");
        String code = row.get("bookingCode").asText();
        assertThat(code).matches("^[A-HJ-NP-Z2-9]{8}$");
        assertThat(row.get("visitDate").asText()).isEqualTo(tomorrow.toString());
        assertThat(row.get("workShiftStart").asText()).isEqualTo(firstSlot);
        assertThat(row.get("startAt").isNull()).isTrue();
        assertThat(row.get("doctorName").isNull()).isTrue();
        assertThat(row.get("specialtyName").asText()).isNotBlank();
        assertThat(row.get("patientName").asText()).isEqualTo("Khách QA");
        assertThat(row.get("phone").asText()).isEqualTo(GUEST_PHONE);

        Map<String, Object> a = jdbc.queryForMap("SELECT channel, status, symptoms, is_designated, doctor_id, "
                + "created_by_user_id, specialty_id FROM appointment WHERE booking_code = ?", code);
        assertThat(a.get("channel")).isEqualTo("GUEST");
        assertThat(a.get("status")).isEqualTo("BOOKED");
        assertThat(a.get("symptoms")).isEqualTo("Đau đầu");
        assertThat(a.get("is_designated")).isEqualTo(false);
        assertThat(a.get("doctor_id")).isNull();
        assertThat(a.get("created_by_user_id")).isNull();
        assertThat(a.get("specialty_id")).isEqualTo(specialtyId);
        Map<String, Object> p = jdbc.queryForMap("SELECT source, owner_user_id FROM patient WHERE phone = ?", GUEST_PHONE);
        assertThat(p.get("source")).isEqualTo("GUEST");
        assertThat(p.get("owner_user_id")).isNull();

        // Lễ tân thấy lịch với kênh GUEST + triệu chứng, không có người đặt hộ (AC-17, AC-18)
        JsonNode listed = listByCode(code);
        assertThat(listed.get("channel").asText()).isEqualTo("GUEST");
        assertThat(listed.get("symptoms").asText()).isEqualTo("Đau đầu");
        assertThat(listed.get("createdByName").isNull()).isTrue();
        assertThat(listed.get("status").asText()).isEqualTo("BOOKED");

        // Cùng SĐT, tên khác hoa/thường + khoảng trắng → cùng hồ sơ (AC-02)
        var second = guest(guestBody("  KHÁCH   qa ", GUEST_PHONE, null, null));
        assertThat(second.getStatus()).as(body(second)).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE phone = ?", Long.class, GUEST_PHONE)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT patient_id) FROM appointment WHERE booker_phone = ?",
                Long.class, GUEST_PHONE)).isEqualTo(1L);

        // Lịch thứ ba cùng SĐT → TOO_MANY_PENDING, không lưu (AC-03)
        var third = guest(guestBody("Khách QA", GUEST_PHONE, null, null));
        assertThat(third.getStatus()).isEqualTo(409);
        assertThat(body(third)).contains("TOO_MANY_PENDING").contains("2 lịch đang chờ khám");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = ?", Long.class, GUEST_PHONE))
                .isEqualTo(2L);

        // Lễ tân hủy được như lịch khác; hủy rồi đặt được lại; họ tên khác → hồ sơ mới (AC-02, AC-18)
        long id = listed.get("id").asLong();
        var cancel = send(post("/api/reception/appointments/" + id + "/cancel"), bearer("letan"), Map.of("reason", "Khách bận"));
        assertThat(cancel.getStatus()).as(body(cancel)).isEqualTo(200);
        var other = guest(guestBody("Người Khác", GUEST_PHONE, null, null));
        assertThat(other.getStatus()).as(body(other)).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE phone = ?", Long.class, GUEST_PHONE)).isEqualTo(2L);
    }

    @Test
    void guestSymptomsBoundaryAndBlankStoredAsNull() throws Exception {
        String max = "a".repeat(500);
        var ok = guest(guestBody("Khách QA", GUEST_PHONE, null, max));
        assertThat(ok.getStatus()).as(body(ok)).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT symptoms FROM appointment WHERE booking_code = ?", String.class,
                json.readTree(body(ok)).get("bookingCode").asText())).hasSize(500);

        var blank = guest(guestBody("Khách QA", GUEST_PHONE, null, "   "));
        assertThat(blank.getStatus()).as(body(blank)).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT symptoms FROM appointment WHERE booking_code = ?", String.class,
                json.readTree(body(blank)).get("bookingCode").asText())).isNull();
    }

    @Test
    void guestPicksDoctorGetsEarliestFreeSlotsAndThenDoctorIsFull() throws Exception {
        var first = guest(guestBody("Khách Một", "0977000773", doctorUserId, "Ho"));
        assertThat(first.getStatus()).as(body(first)).isEqualTo(201);
        JsonNode r1 = json.readTree(body(first));
        var second = guest(guestBody("Khách Hai", "0977000774", doctorUserId, null));
        assertThat(second.getStatus()).as(body(second)).isEqualTo(201);
        JsonNode r2 = json.readTree(body(second));

        var t1 = tomorrow.atTime(LocalTime.parse(firstSlot)).atZone(ZONE).toInstant();
        assertThat(OffsetDateTime.parse(r1.get("startAt").asText()).toInstant()).isEqualTo(t1);
        assertThat(OffsetDateTime.parse(r2.get("startAt").asText()).toInstant()).isEqualTo(t1.plusSeconds(15 * 60));
        assertThat(r1.get("doctorName").asText()).isNotBlank();
        assertThat(r1.get("specialtyName").asText()).isNotBlank();

        Map<String, Object> a = jdbc.queryForMap("SELECT channel, is_designated, doctor_id, specialty_id, symptoms "
                + "FROM appointment WHERE booking_code = ?", r1.get("bookingCode").asText());
        assertThat(a.get("channel")).isEqualTo("GUEST");
        assertThat(a.get("is_designated")).isEqualTo(true);
        assertThat(a.get("doctor_id")).isEqualTo(staffId);
        assertThat(a.get("specialty_id")).isEqualTo(specialtyId);
        assertThat(a.get("symptoms")).isEqualTo("Ho");

        // Lưới giờ của lễ tân: hai giờ đầu đã khóa
        var grid = json.readTree(body(send(get("/api/reception/slots").param("date", tomorrow.toString())
                .param("workShiftId", String.valueOf(workShiftId)).param("doctorUserId", String.valueOf(doctorUserId)),
                bearer("letan"), null)));
        assertThat(grid.get("slots").get(0).get("available").asBoolean()).isFalse();
        assertThat(grid.get("slots").get(1).get("available").asBoolean()).isFalse();
        assertThat(grid.get("slots").get(2).get("available").asBoolean()).isTrue();

        // Ca khám chỉ còn 2 chỗ và đã đủ → DOCTOR_FULL, không lưu (AC-13)
        jdbc.update("UPDATE shift SET max_patients = 2 WHERE doctor_id = ? AND work_date = ?", staffId, tomorrow);
        var full = guest(guestBody("Khách Ba", "0977000775", doctorUserId, null));
        assertThat(full.getStatus()).isEqualTo(409);
        assertThat(body(full)).contains("DOCTOR_FULL").contains("Bác sĩ đã kín lịch buổi này");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = '0977000775'", Long.class))
                .isEqualTo(0L);
    }

    @Test
    void concurrentGuestsForSameDoctorGetDistinctSlots() throws Exception {
        int n = 4;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Map<String, Object> b = guestBody("Khách Song Song " + i, "097700078" + i, doctorUserId, null);
            futures.add(pool.submit((Callable<MockHttpServletResponse>) () -> {
                go.await();
                return guest(b);
            }));
        }
        go.countDown();
        Set<String> starts = new HashSet<>();
        for (Future<MockHttpServletResponse> f : futures) {
            MockHttpServletResponse r = f.get();
            assertThat(r.getStatus()).as(body(r)).isEqualTo(201);
            starts.add(OffsetDateTime.parse(json.readTree(body(r)).get("startAt").asText()).toInstant().toString());
        }
        pool.shutdown();
        assertThat(starts).hasSize(n);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT start_at) FROM appointment WHERE doctor_id = ?", Long.class,
                staffId)).isEqualTo((long) n);
    }

    @Test
    void guestDateShiftDoctorAndSpecialtyRulesAreRejected() throws Exception {
        Map<String, Object> past = guestBody("Khách QA", GUEST_PHONE, null, null);
        past.put("date", LocalDate.now(ZONE).minusDays(1).toString());
        assertThat(body(guest(past))).contains("DATE_OUT_OF_RANGE").contains("Chỉ đặt được trong 7 ngày tới");

        Map<String, Object> far = guestBody("Khách QA", GUEST_PHONE, null, null);
        far.put("date", LocalDate.now(ZONE).plusDays(7).toString());
        assertThat(guest(far).getStatus()).isEqualTo(400);

        Map<String, Object> lastDay = guestBody("Khách QA", GUEST_PHONE, null, null);
        lastDay.put("date", LocalDate.now(ZONE).plusDays(6).toString());
        assertThat(guest(lastDay).getStatus()).as("hôm nay + 6 còn đặt được").isEqualTo(201);

        Map<String, Object> badShift = guestBody("Khách QA", "0977000776", null, null);
        badShift.put("workShiftId", 999_999L);
        assertThat(body(guest(badShift))).contains("Buổi khám không còn mở");

        Map<String, Object> badSpecialty = guestBody("Khách QA", "0977000776", null, null);
        badSpecialty.put("specialtyId", 999_999L);
        assertThat(body(guest(badSpecialty))).contains("SPECIALTY_INVALID").contains("Chuyên khoa không còn hoạt động");

        // Bác sĩ không trực buổi đó (ngày không có phân ca) → NOT_ON_SHIFT (AC-14)
        Map<String, Object> notOnShift = guestBody("Khách QA", "0977000776", doctorUserId, null);
        notOnShift.put("date", tomorrow.plusDays(1).toString());
        var res = guest(notOnShift);
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(body(res)).contains("NOT_ON_SHIFT").contains("Bác sĩ không trực buổi này");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = '0977000776'", Long.class))
                .isEqualTo(0L);
    }

    @Test
    void guestInvalidInputIsFieldErrorAndNothingSaved() throws Exception {
        Map<String, Object> bad = guestBody("  ", "12345", null, "a".repeat(501));
        var res = guest(bad);
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(body(res)).contains("fullName").contains("phone").contains("symptoms");

        for (String phone : List.of("1234567890", "09770007999", "097700079")) {
            Map<String, Object> b = guestBody("Khách QA", phone, null, null);
            assertThat(guest(b).getStatus()).as("SĐT %s", phone).isEqualTo(400);
        }
        Map<String, Object> noDate = guestBody("Khách QA", GUEST_PHONE, null, null);
        noDate.remove("date");
        assertThat(body(guest(noDate))).contains("date");
        Map<String, Object> noShift = guestBody("Khách QA", GUEST_PHONE, null, null);
        noShift.remove("workShiftId");
        assertThat(body(guest(noShift))).contains("workShiftId");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone LIKE ?", Long.class, PHONE_LIKE))
                .isEqualTo(0L);
    }

    @Test
    void guestIsRateLimitedPerIpAfterTenSubmissions() throws Exception {
        Map<String, Object> out = guestBody("Khách QA", GUEST_PHONE, null, null);
        out.put("date", tomorrow.plusDays(30).toString());
        for (int i = 0; i < 10; i++) {
            assertThat(guest(out).getStatus()).as("lần %d", i + 1).isEqualTo(400);
        }
        var res = guest(guestBody("Khách QA", GUEST_PHONE, null, null));
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(body(res)).contains("RATE_LIMITED").contains("Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = ?", Long.class, GUEST_PHONE))
                .isEqualTo(0L);

        // IP khác không bị ảnh hưởng
        String saved = ip;
        ip = "10.77.1." + IP_SEQ.getAndIncrement();
        assertThat(guest(guestBody("Khách QA", GUEST_PHONE, null, null)).getStatus()).isEqualTo(201);
        ip = saved;
    }

    // ---------- Bệnh nhân ----------

    @Test
    void patientBooksForSelfUsingAccountDataNotBrowserData() throws Exception {
        String account = jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class, patientUserId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE owner_user_id = ?", Long.class, patientUserId))
                .isEqualTo(0L);
        String token = bearer("benhnhan");

        Map<String, Object> body = patientBody(null, "Ho khan");
        body.put("fullName", "Kẻ Giả Mạo"); // không được dùng (AC-06)
        body.put("phone", "0999999999");
        var res = patient(token, body);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode row = json.readTree(body(res));
        assertThat(row.get("patientName").asText()).isEqualTo(account);
        assertThat(row.get("phone").asText()).isEqualTo(ACCOUNT_PHONE);

        Map<String, Object> a = jdbc.queryForMap("SELECT channel, booker_phone, symptoms, patient_id, created_by_user_id "
                + "FROM appointment WHERE booking_code = ?", row.get("bookingCode").asText());
        assertThat(a.get("channel")).isEqualTo("WEB");
        assertThat(a.get("booker_phone")).isEqualTo(ACCOUNT_PHONE);
        assertThat(a.get("symptoms")).isEqualTo("Ho khan");
        assertThat(a.get("created_by_user_id")).isNull();
        // Hồ sơ bản thân được tạo từ tài khoản (AC-07)
        Map<String, Object> p = jdbc.queryForMap("SELECT id, source, full_name, phone FROM patient "
                + "WHERE owner_user_id = ?", patientUserId);
        assertThat(p.get("source")).isEqualTo("APP");
        assertThat(p.get("full_name")).isEqualTo(account);
        assertThat(p.get("phone")).isEqualTo(ACCOUNT_PHONE);
        assertThat(a.get("patient_id")).isEqualTo(p.get("id"));

        JsonNode listed = listByCode(row.get("bookingCode").asText());
        assertThat(listed.get("channel").asText()).isEqualTo("WEB");
        assertThat(listed.get("symptoms").asText()).isEqualTo("Ho khan");
        assertThat(listed.get("createdByName").isNull()).isTrue();

        // Lần hai dùng lại hồ sơ SELF, không tạo thêm
        var again = patient(token, patientBody(null, null));
        assertThat(again.getStatus()).as(body(again)).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE owner_user_id = ?", Long.class, patientUserId))
                .isEqualTo(1L);
        // Lần ba cùng SĐT tài khoản → TOO_MANY_PENDING (AC-03)
        var third = patient(token, patientBody(null, null));
        assertThat(third.getStatus()).isEqualTo(409);
        assertThat(body(third)).contains("TOO_MANY_PENDING");
    }

    @Test
    void pendingLimitIsPerVisitDateNotAcrossDays() throws Exception {
        // Thuộc mẫu PHONE_LIKE để @AfterEach dọn; trước đây 0977000555 nằm ngoài mẫu nên chạy lần 2 bị sót dữ liệu
        String phone = "0977000760";
        assertThat(guest(guestBody("Khách Theo Ngày", phone, null, null)).getStatus()).isEqualTo(201);
        assertThat(guest(guestBody("Khách Theo Ngày", phone, null, null)).getStatus()).isEqualTo(201);
        // Lịch thứ ba cùng ngày khám → chặn, thông báo nêu ngày và cách xử lý
        var sameDay = guest(guestBody("Khách Theo Ngày", phone, null, null));
        assertThat(sameDay.getStatus()).isEqualTo(409);
        assertThat(body(sameDay)).contains("TOO_MANY_PENDING")
                .contains("2 lịch đang chờ khám ngày " + tomorrow.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .contains("chọn ngày khác");
        // Ngày khám khác vẫn đặt được: giới hạn tính theo từng ngày, không cộng dồn mọi ngày
        Map<String, Object> nextDay = guestBody("Khách Theo Ngày", phone, null, null);
        nextDay.put("date", tomorrow.plusDays(1).toString());
        var other = guest(nextDay);
        assertThat(other.getStatus()).as(body(other)).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = ?", Long.class, phone))
                .isEqualTo(3L);
    }

    @Test
    void patientWithoutPhoneIsRejected() throws Exception {
        jdbc.update("UPDATE users SET phone = NULL WHERE id = ?", patientUserId);
        var res = patient(bearer("benhnhan"), patientBody(null, null));
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(body(res)).contains("PHONE_REQUIRED").contains("Tài khoản chưa có số điện thoại");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE owner_user_id = ?", Long.class, patientUserId))
                .isEqualTo(0L);
    }

    @Test
    void patientBooksForSomeoneElseUsesTheirPhoneForLimitAndProfile() throws Exception {
        String token = bearer("benhnhan");
        Map<String, Object> other = Map.of("fullName", "Người Thân", "phone", OTHER_PHONE);
        var res = patient(token, patientBody(other, "Sốt"));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode row = json.readTree(body(res));
        assertThat(row.get("patientName").asText()).isEqualTo("Người Thân");
        assertThat(row.get("phone").asText()).isEqualTo(OTHER_PHONE);
        Map<String, Object> a = jdbc.queryForMap("SELECT channel, booker_phone FROM appointment WHERE booking_code = ?",
                row.get("bookingCode").asText());
        assertThat(a.get("channel")).isEqualTo("WEB");
        assertThat(a.get("booker_phone")).isEqualTo(OTHER_PHONE);
        // Hồ sơ người thân không gắn tài khoản người đặt (GĐ-02)
        Map<String, Object> p = jdbc.queryForMap("SELECT owner_user_id, source FROM patient WHERE phone = ?", OTHER_PHONE);
        assertThat(p.get("owner_user_id")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE owner_user_id = ?", Long.class, patientUserId))
                .isEqualTo(0L);

        assertThat(patient(token, patientBody(other, null)).getStatus()).isEqualTo(201);
        var third = patient(token, patientBody(other, null));
        assertThat(third.getStatus()).isEqualTo(409);
        assertThat(body(third)).contains("TOO_MANY_PENDING");
        // Giới hạn tính theo SĐT người khám: đặt cho mình (SĐT tài khoản) vẫn được
        assertThat(patient(token, patientBody(null, null)).getStatus()).isEqualTo(201);
    }

    /** remove-patient-relatives AC-07, AC-10: đặt hộ không SĐT → lịch không hồ sơ, giới hạn lịch chờ theo SĐT tài khoản. */
    @Test
    void patientBooksForSomeoneWithoutPhoneCreatesNoProfileAndCountsAccountPhone() throws Exception {
        String token = bearer("benhnhan");
        long patientsBefore = jdbc.queryForObject("SELECT count(*) FROM patient", Long.class);
        var res = patient(token, patientBody(Map.of("fullName", " Bé Không Số ", "phone", ""), "Sốt"));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode row = json.readTree(body(res));
        assertThat(row.get("patientName").asText()).isEqualTo("Bé Không Số");
        assertThat(row.get("phone").asText()).isEqualTo(ACCOUNT_PHONE);
        Map<String, Object> a = jdbc.queryForMap("SELECT patient_id, patient_name, booker_phone, booked_by_user_id "
                + "FROM appointment WHERE booking_code = ?", row.get("bookingCode").asText());
        assertThat(a.get("patient_id")).isNull();
        assertThat(a.get("patient_name")).isEqualTo("Bé Không Số");
        assertThat(a.get("booker_phone")).isEqualTo(ACCOUNT_PHONE);
        assertThat(((Number) a.get("booked_by_user_id")).longValue()).isEqualTo(patientUserId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient", Long.class)).isEqualTo(patientsBefore);

        // Giới hạn 2 lịch chờ tính theo SĐT tài khoản: thêm lịch cho mình được, lịch thứ ba (đặt hộ không SĐT) bị chặn
        assertThat(patient(token, patientBody(null, null)).getStatus()).isEqualTo(201);
        Map<String, Object> noPhone = new LinkedHashMap<>();
        noPhone.put("fullName", "Bé Không Số"); // bỏ hẳn field phone
        var third = patient(token, patientBody(noPhone, null));
        assertThat(third.getStatus()).as(body(third)).isEqualTo(409);
        assertThat(body(third)).contains("TOO_MANY_PENDING");
    }

    @Test
    void patientEndpointRejectsStaffAndAnonymousAndBadInput() throws Exception {
        assertThat(patient(bearer("letan"), patientBody(null, null)).getStatus()).isEqualTo(403);
        assertThat(patient(bearer("bacsi"), patientBody(null, null)).getStatus()).isEqualTo(403);
        assertThat(patient(null, patientBody(null, null)).getStatus()).isEqualTo(401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = ?", Long.class, ACCOUNT_PHONE))
                .isEqualTo(0L);

        String token = bearer("benhnhan");
        var badOther = patient(token, patientBody(Map.of("fullName", "Người Thân", "phone", "12345"), null));
        assertThat(badOther.getStatus()).isEqualTo(400);
        assertThat(body(badOther)).contains("phone");
        var blankName = patient(token, patientBody(Map.of("fullName", " ", "phone", OTHER_PHONE), null));
        assertThat(blankName.getStatus()).isEqualTo(400);
        assertThat(body(blankName)).contains("fullName");
        var longSymptoms = patient(token, patientBody(null, "a".repeat(501)));
        assertThat(longSymptoms.getStatus()).isEqualTo(400);
        assertThat(body(longSymptoms)).contains("symptoms");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone LIKE ?", Long.class, PHONE_LIKE))
                .isEqualTo(0L);
    }

    @Test
    void patientPicksDoctorGetsEarliestSlot() throws Exception {
        Map<String, Object> b = patientBody(null, null);
        b.remove("specialtyId");
        b.put("doctorUserId", doctorUserId);
        var res = patient(bearer("benhnhan"), b);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode row = json.readTree(body(res));
        assertThat(OffsetDateTime.parse(row.get("startAt").asText()).toInstant())
                .isEqualTo(tomorrow.atTime(LocalTime.parse(firstSlot)).atZone(ZONE).toInstant());
        assertThat(jdbc.queryForObject("SELECT channel FROM appointment WHERE booking_code = ?", String.class,
                row.get("bookingCode").asText())).isEqualTo("WEB");
    }

    @Test
    void patientIsRateLimitedPerAccountAfterTenSubmissions() throws Exception {
        String token = bearer("benhnhan");
        Map<String, Object> out = patientBody(null, null);
        out.put("date", tomorrow.plusDays(30).toString());
        for (int i = 0; i < 10; i++) {
            assertThat(patient(token, out).getStatus()).as("lần %d", i + 1).isEqualTo(400);
        }
        var res = patient(token, patientBody(null, null));
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(body(res)).contains("RATE_LIMITED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE booker_phone = ?", Long.class, ACCOUNT_PHONE))
                .isEqualTo(0L);
        // Khách (khóa theo IP) không bị tính chung với tài khoản
        assertThat(guest(guestBody("Khách QA", GUEST_PHONE, null, null)).getStatus()).isEqualTo(201);
    }

    // ---------- Hồi quy đặt hộ ----------

    @Test
    void staffBookingStillUsesStaffChannelWithoutSymptoms() throws Exception {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("date", tomorrow.toString());
        b.put("workShiftId", workShiftId);
        b.put("phone", STAFF_PHONE);
        b.put("newPatient", Map.of("fullName", "Khách QA", "gender", "Nữ"));
        var res = send(post("/api/reception/appointments"), bearer("letan"), b);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode row = json.readTree(body(res));
        assertThat(row.get("channel").asText()).isEqualTo("STAFF");
        assertThat(row.get("createdByName").asText()).isNotBlank();
        assertThat(row.get("symptoms").isNull()).isTrue();
        assertThat(jdbc.queryForObject("SELECT symptoms FROM appointment WHERE booker_phone = ?", String.class, STAFF_PHONE))
                .isNull();
    }

    // ---------- Helper ----------

    private Map<String, Object> guestBody(String name, String phone, Long doctor, String symptoms) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", tomorrow.toString());
        m.put("workShiftId", workShiftId);
        if (doctor != null) {
            m.put("doctorUserId", doctor);
        } else {
            m.put("specialtyId", specialtyId);
        }
        m.put("fullName", name);
        m.put("phone", phone);
        if (symptoms != null) m.put("symptoms", symptoms);
        return m;
    }

    private Map<String, Object> patientBody(Map<String, Object> other, String symptoms) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", tomorrow.toString());
        m.put("workShiftId", workShiftId);
        m.put("specialtyId", specialtyId);
        if (symptoms != null) m.put("symptoms", symptoms);
        if (other != null) m.put("other", other);
        return m;
    }

    private MockHttpServletResponse guest(Map<String, Object> body) throws Exception {
        return send(post("/api/public/bookings"), null, body);
    }

    private MockHttpServletResponse patient(String auth, Map<String, Object> body) throws Exception {
        return send(post("/api/bookings"), auth, body);
    }

    private JsonNode listByCode(String code) throws Exception {
        var res = send(get("/api/reception/appointments").param("from", tomorrow.toString()).param("to", tomorrow.toString())
                .param("q", code), bearer("letan"), null);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        JsonNode content = json.readTree(body(res)).get("content");
        assertThat(content).hasSize(1);
        return content.get(0);
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req, String auth, Map<String, Object> body) throws Exception {
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (auth != null) req.header("Authorization", auth);
        String remote = ip;
        req.with(r -> {
            r.setRemoteAddr(remote);
            return r;
        });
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
