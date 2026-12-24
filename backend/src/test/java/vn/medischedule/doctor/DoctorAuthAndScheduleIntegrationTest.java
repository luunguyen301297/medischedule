package vn.medischedule.doctor;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.auth.service.TotpService;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Integration test Khu Bác sĩ — Lô 2 (D0-A, D0-B, D4) trên DB qa_* thật + Flyway V41.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DoctorAuthAndScheduleIntegrationTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired TotpService totp;

    private String adminToken;
    private String receptionToken;
    private Long specialtyId;
    private Long morningShiftId;
    private Long afternoonShiftId;
    private final List<Long> createdUserIds = new ArrayList<>();
    private final LocalDate tomorrow = LocalDate.now(CLINIC_ZONE).plusDays(1);
    private final String run = String.valueOf(System.nanoTime() % 1_000_000L);

    @BeforeEach
    void setUp() throws Exception {
        adminToken = loginRaw("admin", "admin@123").get("accessToken").asText();
        receptionToken = loginRaw("letan", "demo@123").get("accessToken").asText();
        specialtyId = jdbc.queryForObject("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 1", Long.class);
        // Chọn theo tên (V10): lấy theo giờ sẽ dính ca 00:00 "QA Ca Cả Ngày" do test khác để lại
        morningShiftId = shiftId("Sáng");
        afternoonShiftId = shiftId("Chiều");
    }

    @AfterEach
    void cleanUp() {
        for (Long uid : createdUserIds) {
            Long staffId = jdbc.query(
                    "SELECT id FROM staff WHERE user_id = ?",
                    rs -> rs.next() ? rs.getLong(1) : null,
                    uid);
            if (staffId != null) {
                jdbc.update("DELETE FROM appointment WHERE doctor_id = ?", staffId);
                jdbc.update("DELETE FROM shift_request WHERE doctor_id = ? OR target_doctor_id = ?", staffId, staffId);
                jdbc.update("DELETE FROM shift WHERE doctor_id = ?", staffId);
                jdbc.update("DELETE FROM staff WHERE id = ?", staffId);
            }
            jdbc.update("DELETE FROM work_assignment WHERE user_id = ?", uid);
            jdbc.update("DELETE FROM doctor_recovery_request WHERE user_id = ?", uid);
            jdbc.update("DELETE FROM trusted_device WHERE user_id = ?", uid);
            jdbc.update("DELETE FROM audit_log WHERE user_id = ?", uid);
            jdbc.update("DELETE FROM users WHERE id = ?", uid);
        }
    }

    @Test
    void doctorActivation2faTrustedDeviceAndRecoveryFlow() throws Exception {
        // 1. Admin tạo tài khoản DOCTOR mới -> trả về doctorCode (BSxxxx) + activationCode (AC-01)
        String email = "bs.l2." + run + "@medischedule.local";
        String username = "bsl2_" + run;
        JsonNode created = body(mvc.perform(auth(post("/api/admin/users"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "email", email,
                        "username", username,
                        "password", "TempPass@123",
                        "fullName", "BS. Lô 2 " + run,
                        "role", "DOCTOR")))).andReturn(), 201);
        long docUserId = created.get("id").asLong();
        createdUserIds.add(docUserId);
        String doctorCode = created.get("doctorCode").asText();
        String activationCode = created.get("activationCode").asText();
        assertThat(created.get("activationRequired").asBoolean()).isTrue();
        assertThat(doctorCode).startsWith("BS");
        assertThat(activationCode).startsWith("MS-");

        // 2. Đăng nhập thẳng khi chưa kích hoạt -> 403 DOCTOR_ACTIVATION_REQUIRED (AC-02)
        JsonNode blocked = body(mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", doctorCode, "password", "TempPass@123"))))
                .andReturn(), 403);
        assertThat(blocked.get("code").asText()).isEqualTo("DOCTOR_ACTIVATION_REQUIRED");

        // 3. Nhập sai mã kích hoạt -> 401; đúng mã (không phân biệt gạch nối/hoa thường) -> trả QR secret (AC-03, AC-04)
        assertThat(mvc.perform(post("/api/auth/doctor/activation/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", doctorCode, "activationCode", "MS-WRONG-CODE"))))
                .andReturn().getResponse().getStatus()).isEqualTo(401);

        JsonNode started = body(mvc.perform(post("/api/auth/doctor/activation/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "login", doctorCode,
                        "activationCode", activationCode.replace("-", "").toLowerCase()))))
                .andReturn(), 200);
        String secret = started.get("totpSecret").asText();
        String sessionToken = started.get("activationSessionToken").asText();
        assertThat(started.get("otpauthUri").asText()).contains("otpauth://totp/");

        // Token kích hoạt không được dùng để gọi API nghiệp vụ (TL Action Item #1)
        assertThat(mvc.perform(auth(get("/api/doctor/security/2fa"), sessionToken))
                .andReturn().getResponse().getStatus()).isEqualTo(401);

        // Hoàn tất kích hoạt (AC-03)
        String code1 = totp.currentCode(secret);
        JsonNode activated = body(mvc.perform(post("/api/auth/doctor/activation/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "activationSessionToken", sessionToken,
                        "newPassword", "StrongPass@123",
                        "totpCode", code1,
                        "acceptedConfidentiality", true,
                        "rememberDevice", true,
                        "deviceLabel", "PC-QA"))))
                .andReturn(), 200);
        String docToken = activated.get("accessToken").asText();
        String deviceToken = activated.get("trustedDeviceToken").asText();
        assertThat(docToken).isNotBlank();
        assertThat(deviceToken).isNotBlank();

        // Bác sĩ kích hoạt xong vào thẳng khu /doctor/schedule được ngay (không 403 DOCTOR_PROFILE_REQUIRED)
        assertThat(mvc.perform(auth(get("/api/doctor/schedule")
                .param("from", tomorrow.toString())
                .param("to", tomorrow.plusDays(6).toString()), docToken))
                .andReturn().getResponse().getStatus()).isEqualTo(200);

        // 4. Đăng nhập lại kèm trustedDeviceToken -> bỏ qua 2FA (AC-06)
        JsonNode trustedLogin = body(mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "login", doctorCode,
                        "password", "StrongPass@123",
                        "trustedDeviceToken", deviceToken))))
                .andReturn(), 200);
        assertThat(trustedLogin.get("mfaRequired").asBoolean()).isFalse();
        assertThat(trustedLogin.get("accessToken").asText()).isNotBlank();

        // Đăng nhập không có trustedDeviceToken -> yêu cầu 2FA TOTP (AC-05)
        JsonNode mfaChallenge = body(mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", doctorCode, "password", "StrongPass@123"))))
                .andReturn(), 200);
        assertThat(mfaChallenge.get("mfaRequired").asBoolean()).isTrue();
        assertThat(mfaChallenge.get("mfaToken").asText()).isNotBlank();

        // 5. Gửi yêu cầu Quên mật khẩu / mất thiết bị 2FA -> Admin duyệt cấp lại mã (AC-09)
        assertThat(mvc.perform(post("/api/auth/doctor/recovery-requests")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "login", doctorCode,
                        "reason", "Đổi điện thoại mới mất ứng dụng Google Authenticator"))))
                .andReturn().getResponse().getStatus()).isEqualTo(201);

        JsonNode recoveryList = body(mvc.perform(auth(get("/api/admin/doctor-recovery-requests?status=PENDING"), adminToken))
                .andReturn(), 200);
        long recId = -1;
        for (JsonNode r : recoveryList) {
            if (r.get("userId").asLong() == docUserId) {
                recId = r.get("id").asLong();
                break;
            }
        }
        assertThat(recId).isPositive();

        JsonNode resolved = body(mvc.perform(auth(post("/api/admin/doctor-recovery-requests/" + recId + "/resolve"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("action", "RESET", "note", "Đã xác minh qua điện thoại"))))
                .andReturn(), 200);
        assertThat(resolved.get("activationCode").asText()).startsWith("MS-");
        assertThat(resolved.get("user").get("totpEnabled").asBoolean()).isFalse();

        // 6. Tài khoản demo 'bacsi' chưa bật 2FA vẫn đăng nhập thẳng bình thường (AC-08)
        JsonNode bacsiLogin = loginRaw("bacsi", "demo@123");
        assertThat(bacsiLogin.get("accessToken").asText()).isNotBlank();
        assertThat(bacsiLogin.get("mfaRequired").asBoolean()).isFalse();
    }

    @Test
    void doctorScheduleSwapApprovalAndUnavailableReceptionR3Flow() throws Exception {
        // Tạo 2 bác sĩ độc lập để không đụng dữ liệu phân ca của demo 'bacsi'
        String emailA = "bs.a." + run + "@medischedule.local";
        String emailB = "bs.b." + run + "@medischedule.local";
        long userA = createAndActivateDoctorDirect(emailA, "bsa_" + run, "BS. An " + run);
        long userB = createAndActivateDoctorDirect(emailB, "bsb_" + run, "BS. Bình " + run);
        createdUserIds.add(userA);
        createdUserIds.add(userB);

        String tokenA = loginRaw(emailA, "Pass@1234").get("accessToken").asText();

        // Phân ca cho BS A làm ca Sáng ngày mai, BS B làm ca Chiều ngày mai
        body(mvc.perform(auth(post("/api/admin/work-schedule"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "date", tomorrow.toString(),
                        "shiftId", morningShiftId,
                        "userIds", List.of(userA))))).andReturn(), 201);
        body(mvc.perform(auth(post("/api/admin/work-schedule"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "date", tomorrow.toString(),
                        "shiftId", afternoonShiftId,
                        "userIds", List.of(userB))))).andReturn(), 201);

        // 1. BS A gửi yêu cầu hoán đổi ca với BS B (D4 / AC-11)
        JsonNode swapReq = body(mvc.perform(auth(post("/api/doctor/schedule/swap-requests"), tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "sourceDate", tomorrow.toString(),
                        "sourceWorkShiftId", morningShiftId,
                        "targetDate", tomorrow.toString(),
                        "targetWorkShiftId", afternoonShiftId,
                        "targetDoctorUserId", userB,
                        "reason", "Hội chẩn chuyên khoa buổi sáng"))))
                .andReturn(), 201);
        long swapId = swapReq.get("id").asLong();
        assertThat(swapReq.get("status").asText()).isEqualTo("PENDING");

        // Admin duyệt đổi ca -> tự động hoán đổi work_assignment của BS A và BS B (AC-13)
        JsonNode approved = body(mvc.perform(auth(post("/api/admin/shift-requests/" + swapId + "/approve"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"Đồng ý hoán đổi\"}")).andReturn(), 200);
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");

        Integer aInAfternoon = jdbc.queryForObject(
                "SELECT count(*) FROM work_assignment WHERE work_date = ? AND work_shift_id = ? AND user_id = ?",
                Integer.class, tomorrow, afternoonShiftId, userA);
        Integer bInMorning = jdbc.queryForObject(
                "SELECT count(*) FROM work_assignment WHERE work_date = ? AND work_shift_id = ? AND user_id = ?",
                Integer.class, tomorrow, morningShiftId, userB);
        assertThat(aInAfternoon).isEqualTo(1);
        assertThat(bInMorning).isEqualTo(1);

        // 2. Đặt 1 lịch hẹn cho BS A ở ca Chiều ngày mai, rồi BS A báo bận đột xuất (AC-14, AC-15, AC-16)
        JsonNode booked = body(mvc.perform(auth(post("/api/reception/appointments"), receptionToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "date", tomorrow.toString(),
                        "workShiftId", afternoonShiftId,
                        "doctorUserId", userA,
                        "startTime", "13:00",
                        "phone", "0988777666",
                        "newPatient", Map.of("fullName", "BN Báo Bận " + run)))))
                .andReturn(), 201);
        long aptId = booked.get("id").asLong();

        // BS A báo bận ca Chiều ngày mai -> chuyển sang Lễ tân R3
        JsonNode unavail = body(mvc.perform(auth(post("/api/doctor/schedule/unavailable-requests"), tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "workDate", tomorrow.toString(),
                        "workShiftId", afternoonShiftId,
                        "reason", "Công tác đột xuất"))))
                .andReturn(), 201);
        long unavailId = unavail.get("id").asLong();

        // Đặt lịch mới vào BS A ở ca Chiều ngày mai phải bị chặn 409 DOCTOR_UNAVAILABLE_ON_SHIFT (Major 1 / GĐ-05)
        JsonNode blockedBook = body(mvc.perform(auth(post("/api/reception/appointments"), receptionToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "date", tomorrow.toString(),
                        "workShiftId", afternoonShiftId,
                        "doctorUserId", userA,
                        "startTime", "13:30",
                        "phone", "0988777555",
                        "newPatient", Map.of("fullName", "BN Bị Chặn " + run)))))
                .andReturn(), 409);
        assertThat(blockedBook.get("code").asText()).isEqualTo("DOCTOR_UNAVAILABLE_ON_SHIFT");

        // Lễ tân chưa điều phối hết lịch hẹn mà bấm handle không force -> 409 UNHANDLED_APPOINTMENTS_REMAIN (AC-16)
        JsonNode notReady = body(mvc.perform(auth(post("/api/reception/shift-alerts/" + unavailId + "/handle"), receptionToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn(), 409);
        assertThat(notReady.get("code").asText()).isEqualTo("UNHANDLED_APPOINTMENTS_REMAIN");

        // Lễ tân phân BS B làm thêm ca Chiều để nhận chuyển lịch, hoặc hủy lịch hẹn -> ở đây hủy lịch hẹn rồi hoàn tất R3
        body(mvc.perform(auth(post("/api/reception/appointments/" + aptId + "/cancel"), receptionToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Đã báo bệnh nhân đặt lại ngày khác\"}")).andReturn(), 200);

        JsonNode handled = body(mvc.perform(auth(post("/api/reception/shift-alerts/" + unavailId + "/handle"), receptionToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"Đã liên hệ bệnh nhân xong\"}")).andReturn(), 200);
        assertThat(handled.get("status").asText()).isEqualTo("HANDLED");

        // Phân ca của BS A ở ca Chiều ngày mai đã được gỡ tự động
        Integer aStillOnAfternoon = jdbc.queryForObject(
                "SELECT count(*) FROM work_assignment WHERE work_date = ? AND work_shift_id = ? AND user_id = ?",
                Integer.class, tomorrow, afternoonShiftId, userA);
        assertThat(aStillOnAfternoon).isZero();
    }

    private long createAndActivateDoctorDirect(String email, String username, String fullName) throws Exception {
        JsonNode created = body(mvc.perform(auth(post("/api/admin/users"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "email", email,
                        "username", username,
                        "password", "Pass@1234",
                        "fullName", fullName,
                        "role", "DOCTOR")))).andReturn(), 201);
        long uid = created.get("id").asLong();
        // Bỏ cờ activationRequired để test D4 nhanh gọn (tương tự tài khoản bác sĩ đang hoạt động)
        jdbc.update("UPDATE users SET activation_required = FALSE WHERE id = ?", uid);
        jdbc.update("UPDATE staff SET specialty_id = ? WHERE user_id = ?", specialtyId, uid);
        return uid;
    }

    private Long shiftId(String name) {
        return jdbc.queryForObject("SELECT id FROM work_shift WHERE active AND name = ?", Long.class, name);
    }

    private JsonNode loginRaw(String login, String password) throws Exception {
        return body(mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", login, "password", password))))
                .andReturn(), 200);
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req, String token) {
        return req.header("Authorization", "Bearer " + token);
    }

    private JsonNode body(MvcResult res, int expectedStatus) throws Exception {
        assertThat(res.getResponse().getStatus()).isEqualTo(expectedStatus);
        return json.readTree(res.getResponse().getContentAsString());
    }
}
