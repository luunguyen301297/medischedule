package vn.medischedule.emr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.QaIntegrationTest;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Kiểm thử tích hợp toàn trình phân hệ Bác sĩ Lô 1 (D3, D1, D2, D5) qua HTTP thật trên DB tạm qa_doctor_core.
 * Không gắn @Transactional trên lớp test để kiểm tra đúng hành vi transaction và open-in-view: false.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DoctorCoreIntegrationTest extends QaIntegrationTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String DEMO_PASSWORD = "demo@123";
    private static final String PHONE_1 = "0977100101";
    private static final String PHONE_2 = "0977100102";
    private static final String PHONE_3 = "0977100103";
    private static final String ROOM_A = "QA-DOC-A";
    private static final String ROOM_B = "QA-DOC-B";
    private static final String SHIFT_NAME = "QA Ca Bác Sĩ Cả Ngày";
    private static final String LAB_NAME = "QA Công thức máu tổng quát";
    private static final String DRUG_ALLERGY = "QA Hapacol 500";
    private static final String DRUG_DUP = "QA Efferalgan 500";
    private static final String DRUG_SAFE = "QA Vitamin C 500";

    /** AI giả: giữ mọi yêu cầu tới khi test mở chốt, rồi trả một phát hiện. */
    static final CountDownLatch AI_GATE = new CountDownLatch(1);

    @DynamicPropertySource
    static void ai(DynamicPropertyRegistry registry) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", ex -> {
            try {
                AI_GATE.await(120, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] res = """
                    {"choices":[{"message":{"content":"{\\"findings\\":[{\\"drug\\":1,\\"issue\\":\\"QA phát hiện\\"}]}"}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, res.length);
            ex.getResponseBody().write(res);
            ex.close();
        });
        server.start();
        registry.add("app.ai.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    LocalDate today = LocalDate.now(VN);
    long specialtyAId;
    long specialtyBId;
    long doctorAUserId;
    long doctorBUserId;
    String doctorBLogin;
    long allDayShiftId;
    long labServiceId;
    long drugAllergyId;
    long drugDupId;
    long drugSafeId;

    @BeforeEach
    void setUp() {
        var spIds = jdbc.queryForList("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 2", Long.class);
        specialtyAId = spIds.get(0);
        specialtyBId = spIds.size() > 1 ? spIds.get(1) : specialtyAId;
        jdbc.update("UPDATE specialty SET slot_minutes = 15 WHERE id IN (?, ?)", specialtyAId, specialtyBId);

        jdbc.update("INSERT INTO room (name, specialty_id, active) VALUES (?, ?, TRUE) "
                + "ON CONFLICT (name) DO UPDATE SET active = TRUE, specialty_id = EXCLUDED.specialty_id",
                ROOM_A, specialtyAId);
        jdbc.update("INSERT INTO room (name, specialty_id, active) VALUES (?, ?, TRUE) "
                + "ON CONFLICT (name) DO UPDATE SET active = TRUE, specialty_id = EXCLUDED.specialty_id",
                ROOM_B, specialtyBId);

        doctorAUserId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'bacsi'", Long.class);
        jdbc.update("UPDATE users SET enabled = TRUE WHERE id = ?", doctorAUserId);
        jdbc.update("INSERT INTO staff (user_id, full_name, specialty_id, active) SELECT id, full_name, ?, TRUE FROM users WHERE id = ? "
                + "ON CONFLICT (user_id) DO UPDATE SET specialty_id = EXCLUDED.specialty_id, active = TRUE",
                specialtyAId, doctorAUserId);

        doctorBUserId = jdbc.queryForObject("""
                SELECT u.id FROM users u JOIN roles r ON r.id = u.role_id
                WHERE r.code = 'DOCTOR' AND u.id <> ? ORDER BY u.id LIMIT 1
                """, Long.class, doctorAUserId);
        jdbc.update("UPDATE users SET enabled = TRUE, password_hash = (SELECT password_hash FROM users WHERE id = ?) WHERE id = ?",
                doctorAUserId, doctorBUserId);
        doctorBLogin = jdbc.queryForObject("SELECT COALESCE(username, email) FROM users WHERE id = ?",
                String.class, doctorBUserId);
        jdbc.update("INSERT INTO staff (user_id, full_name, specialty_id, active) SELECT id, full_name, ?, TRUE FROM users WHERE id = ? "
                + "ON CONFLICT (user_id) DO UPDATE SET specialty_id = EXCLUDED.specialty_id, active = TRUE",
                specialtyBId, doctorBUserId);

        jdbc.update("""
                INSERT INTO work_shift (name, start_time, end_time, color, active)
                VALUES (?, TIME '00:00', TIME '23:59', '#0e7490', TRUE)
                ON CONFLICT ((lower(name))) DO UPDATE SET start_time = TIME '00:00', end_time = TIME '23:59', active = TRUE
                """, SHIFT_NAME);
        allDayShiftId = jdbc.queryForObject("SELECT id FROM work_shift WHERE lower(name) = lower(?)", Long.class, SHIFT_NAME);

        cleanUp();

        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                today, allDayShiftId, doctorAUserId);
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                today, allDayShiftId, doctorBUserId);
        // Xóa ca IN_PROGRESS còn sót của bác sĩ A/B (nếu có từ dữ liệu seed) để bắt đầu ca sạch
        jdbc.update("UPDATE appointment SET status = 'DONE', finished_at = now() "
                + "WHERE status = 'IN_PROGRESS' AND doctor_id IN (SELECT id FROM staff WHERE user_id IN (?, ?))",
                doctorAUserId, doctorBUserId);

        jdbc.update("INSERT INTO service (name, type, price, active) VALUES (?, 'LAB', 120000, TRUE)", LAB_NAME);
        labServiceId = jdbc.queryForObject("SELECT id FROM service WHERE name = ? ORDER BY id DESC LIMIT 1", Long.class, LAB_NAME);

        jdbc.update("INSERT INTO drug (name, active_ingredient, unit, sale_price, min_stock, active) VALUES (?, 'Paracetamol', 'Viên', 2000, 5, TRUE)", DRUG_ALLERGY);
        drugAllergyId = jdbc.queryForObject("SELECT id FROM drug WHERE name = ? ORDER BY id DESC LIMIT 1", Long.class, DRUG_ALLERGY);
        jdbc.update("INSERT INTO drug (name, active_ingredient, unit, sale_price, min_stock, active) VALUES (?, 'Paracetamol', 'Viên', 3500, 5, TRUE)", DRUG_DUP);
        drugDupId = jdbc.queryForObject("SELECT id FROM drug WHERE name = ? ORDER BY id DESC LIMIT 1", Long.class, DRUG_DUP);
        jdbc.update("INSERT INTO drug (name, active_ingredient, unit, sale_price, min_stock, active) VALUES (?, 'Acid ascorbic', 'Viên', 1500, 5, TRUE)", DRUG_SAFE);
        drugSafeId = jdbc.queryForObject("SELECT id FROM drug WHERE name = ? ORDER BY id DESC LIMIT 1", Long.class, DRUG_SAFE);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("""
                DELETE FROM prescription_item WHERE prescription_id IN (
                    SELECT rx.id FROM prescription rx JOIN appointment a ON a.id = rx.appointment_id
                    WHERE a.booker_phone IN (?, ?, ?) OR a.work_shift_id = ?)
                """, PHONE_1, PHONE_2, PHONE_3, allDayShiftId);
        jdbc.update("""
                DELETE FROM prescription WHERE appointment_id IN (
                    SELECT id FROM appointment WHERE booker_phone IN (?, ?, ?) OR work_shift_id = ?)
                """, PHONE_1, PHONE_2, PHONE_3, allDayShiftId);
        jdbc.update("""
                DELETE FROM lab_order WHERE appointment_id IN (
                    SELECT id FROM appointment WHERE booker_phone IN (?, ?, ?) OR work_shift_id = ?)
                """, PHONE_1, PHONE_2, PHONE_3, allDayShiftId);
        jdbc.update("""
                DELETE FROM medical_record WHERE appointment_id IN (
                    SELECT id FROM appointment WHERE booker_phone IN (?, ?, ?) OR work_shift_id = ?)
                """, PHONE_1, PHONE_2, PHONE_3, allDayShiftId);
        jdbc.update("DELETE FROM care_plan WHERE patient_id IN (SELECT id FROM patient WHERE phone IN (?, ?, ?))",
                PHONE_1, PHONE_2, PHONE_3);
        jdbc.update("DELETE FROM appointment WHERE booker_phone IN (?, ?, ?) OR work_shift_id = ?",
                PHONE_1, PHONE_2, PHONE_3, allDayShiftId);
        jdbc.update("DELETE FROM patient WHERE phone IN (?, ?, ?)", PHONE_1, PHONE_2, PHONE_3);
        jdbc.update("DELETE FROM shift WHERE work_shift_id = ?", allDayShiftId);
        jdbc.update("DELETE FROM work_assignment WHERE work_shift_id = ?", allDayShiftId);
        jdbc.update("DELETE FROM drug WHERE name IN (?, ?, ?)", DRUG_ALLERGY, DRUG_DUP, DRUG_SAFE);
        jdbc.update("DELETE FROM service WHERE name = ?", LAB_NAME);
        jdbc.update("UPDATE staff SET active = TRUE WHERE user_id IN (?, ?)", doctorAUserId, doctorBUserId);
    }

    @Test
    void rbacBlocksNonDoctorAndInactiveStaffWhilePublicQueueDisplayWorks() throws Exception {
        String letan = bearer("letan");
        String duocsi = bearer("duocsi");
        String benhnhan = bearer("benhnhan");
        String bacsi = bearer("bacsi");

        // Không token → 401; sai vai trò → 403 (AC-02)
        assertThat(send(get("/api/doctor/queue"), null, null).getStatus()).isEqualTo(401);
        assertThat(send(get("/api/doctor/queue"), letan, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/doctor/substitutions"), duocsi, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/doctor/emr/patients").param("q", "BN"), benhnhan, null).getStatus()).isEqualTo(403);

        // Bác sĩ có staff.active = false bị chặn 403 DOCTOR_PROFILE_REQUIRED trên cả queue, drugs và EMR
        jdbc.update("UPDATE staff SET active = FALSE WHERE user_id = ?", doctorAUserId);
        var inactiveRes = send(get("/api/doctor/emr/patients").param("q", "BN"), bacsi, null);
        assertThat(inactiveRes.getStatus()).isEqualTo(403);
        assertThat(json.readTree(body(inactiveRes)).get("code").asText()).isEqualTo("DOCTOR_PROFILE_REQUIRED");
        jdbc.update("UPDATE staff SET active = TRUE WHERE user_id = ?", doctorAUserId);

        // Màn hình gọi số công khai không cần đăng nhập (AC-11)
        var pub = send(get("/api/public/queue-display"), null, null);
        assertThat(pub.getStatus()).isEqualTo(200);
        assertThat(json.readTree(body(pub)).has("calling")).isTrue();
    }

    @Test
    void queueCallBusyRecallNoShowAndTransferFlow() throws Exception {
        String letan = bearer("letan");
        String docA = bearer("bacsi");
        String docB = bearer(doctorBLogin);

        long appt1 = createWalkIn(letan, doctorAUserId, PHONE_1, "Trần Văn Một", "Dị ứng Paracetamol");
        long appt2 = createWalkIn(letan, doctorAUserId, PHONE_2, "Nguyễn Thị Hai", null);
        long appt3 = createWalkIn(letan, doctorAUserId, PHONE_3, "Phạm Văn Ba", null);

        // 1. Xem hàng đợi bác sĩ A (AC-04)
        JsonNode board0 = json.readTree(body(send(get("/api/doctor/queue").param("workShiftId", String.valueOf(allDayShiftId)), docA, null)));
        assertThat(board0.get("waitingCount").asInt()).isEqualTo(3);

        // 2. Gọi số tiếp theo → appt1 vào IN_PROGRESS, callCount = 1 (AC-05)
        var call1 = send(post("/api/doctor/queue/call-next").param("workShiftId", String.valueOf(allDayShiftId)), docA, null);
        assertThat(call1.getStatus()).as(body(call1)).isEqualTo(200);
        JsonNode called1 = json.readTree(body(call1));
        assertThat(called1.get("appointmentId").asLong()).isEqualTo(appt1);
        assertThat(called1.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(called1.get("callCount").asInt()).isEqualTo(1);

        // 3. Đang có 1 ca IN_PROGRESS, gọi thêm ca khác → 409 DOCTOR_BUSY (AC-06)
        var busyRes = send(post("/api/doctor/appointments/" + appt2 + "/call"), docA, null);
        assertThat(busyRes.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(busyRes)).get("code").asText()).isEqualTo("DOCTOR_BUSY");

        // 4. Màn hình gọi số công khai phản ánh appt1 là latestCalled & calling (AC-11)
        JsonNode display = json.readTree(body(send(get("/api/public/queue-display"), null, null)));
        assertThat(display.get("latestCalled").get("appointmentId").asLong()).isEqualTo(appt1);

        // 5. Chuyển appt1 đang IN_PROGRESS sang bác sĩ B → về CHECKED_IN ở bác sĩ B, bác sĩ A rảnh để gọi ca mới (AC-09)
        var optRes = send(get("/api/doctor/appointments/" + appt1 + "/transfer-options"), docA, null);
        assertThat(optRes.getStatus()).isEqualTo(200);
        var transferRes = send(post("/api/doctor/appointments/" + appt1 + "/transfer"), docA,
                Map.of("doctorUserId", doctorBUserId, "reason", "Cần khám chuyên khoa của bác sĩ B"));
        assertThat(transferRes.getStatus()).as(body(transferRes)).isEqualTo(200);
        JsonNode transferred = json.readTree(body(transferRes));
        assertThat(transferred.get("status").asText()).isEqualTo("CHECKED_IN");
        assertThat(transferred.get("callCount").asInt()).isEqualTo(0);
        assertThat(transferred.get("designated").asBoolean()).isFalse();

        Integer transferAudits = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE action = 'APPOINTMENT_TRANSFER' AND entity_id = ?",
                Integer.class, appt1);
        assertThat(transferAudits).isEqualTo(1);

        JsonNode boardB = json.readTree(body(send(get("/api/doctor/queue"), docB, null)));
        assertThat(boardB.get("items").toString()).contains(String.valueOf(appt1));

        // 6. Trên appt2: chưa gọi đủ 3 lần thì chặn NO_SHOW 409 CALL_COUNT_INSUFFICIENT (AC-08); nhắc đủ 3 lần thì cho NO_SHOW (AC-07)
        var earlyNoShow = send(post("/api/doctor/appointments/" + appt2 + "/no-show"), docA, null);
        assertThat(earlyNoShow.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(earlyNoShow)).get("code").asText()).isEqualTo("CALL_COUNT_INSUFFICIENT");

        for (int i = 1; i <= 3; i++) {
            var recall = send(post("/api/doctor/appointments/" + appt2 + "/recall"), docA, null);
            assertThat(recall.getStatus()).isEqualTo(200);
            assertThat(json.readTree(body(recall)).get("callCount").asInt()).isEqualTo(i);
        }
        var okNoShow = send(post("/api/doctor/appointments/" + appt2 + "/no-show"), docA, null);
        assertThat(okNoShow.getStatus()).isEqualTo(200);
        assertThat(json.readTree(body(okNoShow)).get("status").asText()).isEqualTo("NO_SHOW");

        // Bác sĩ A gọi appt3 bình thường
        assertThat(send(post("/api/doctor/appointments/" + appt3 + "/call"), docA, null).getStatus()).isEqualTo(200);
    }

    @Test
    void clinicalExamLabFileCarePlanPrescriptionSubstitutionCopyAndEmrAuditEndToEnd() throws Exception {
        String letan = bearer("letan");
        String docA = bearer("bacsi");
        String docB = bearer(doctorBLogin);
        String duocsi = bearer("duocsi");

        long appt1 = createWalkIn(letan, doctorAUserId, PHONE_1, "Lê Hoàng Minh", "Dị ứng Paracetamol");
        JsonNode called = json.readTree(body(send(post("/api/doctor/appointments/" + appt1 + "/call"), docA, null)));
        long patientId = called.get("patientId").asLong();
        String patientCode = called.get("patientCode").asText();

        // 1. Validate sinh hiệu sai / NaN / ngày tái khám <= hôm nay → 400 kèm fields (AC-13)
        var badDraft = send(put("/api/doctor/visits/" + appt1 + "/record"), docA, Map.of(
                "symptoms", "Sốt cao",
                "vitals", Map.of("bp", "sai", "temp", "NaN", "spo2", "150"),
                "followUpDate", today.toString()));
        assertThat(badDraft.getStatus()).isEqualTo(400);
        JsonNode badFields = json.readTree(body(badDraft)).get("fields");
        assertThat(badFields.has("bp")).isTrue();
        assertThat(badFields.has("temp")).isTrue();
        assertThat(badFields.has("spo2")).isTrue();
        assertThat(badFields.has("followUpDate")).isTrue();

        // 2. Lưu nháp chưa có ICD-10 → thành công nhưng bấm complete bị chặn 400 RECORD_INCOMPLETE (AC-12, AC-18)
        var draft1 = send(put("/api/doctor/visits/" + appt1 + "/record"), docA, Map.of(
                "symptoms", "Đau đầu, tăng huyết áp",
                "medicalHistory", "Tăng huyết áp 2 năm",
                "vitals", Map.of("bp", "150/95", "pulse", "84", "temp", "37,0", "spo2", "98", "weight", "68")));
        assertThat(draft1.getStatus()).as(body(draft1)).isEqualTo(200);

        var incomplete = send(post("/api/doctor/visits/" + appt1 + "/complete"), docA, null);
        assertThat(incomplete.getStatus()).isEqualTo(400);
        assertThat(json.readTree(body(incomplete)).get("code").asText()).isEqualTo("RECORD_INCOMPLETE");

        // 3. Chỉ định CLS, hủy 1 phiếu ORDERED (AC-15), tạo phiếu thứ 2 + nhập kết quả + upload PDF riêng tư (AC-14)
        var lab1Res = send(post("/api/doctor/visits/" + appt1 + "/lab-orders"), docA, Map.of("serviceId", labServiceId));
        assertThat(lab1Res.getStatus()).isEqualTo(201);
        long cancelLabId = json.readTree(body(lab1Res)).get(0).get("id").asLong();
        assertThat(send(delete("/api/doctor/lab-orders/" + cancelLabId), docA, null).getStatus()).isEqualTo(200);

        var lab2Res = send(post("/api/doctor/visits/" + appt1 + "/lab-orders"), docA, Map.of("serviceId", labServiceId));
        long activeLabId = json.readTree(body(lab2Res)).get(0).get("id").asLong();

        var recLabRes = send(put("/api/doctor/lab-orders/" + activeLabId + "/result"), docA, Map.of(
                "resultText", "Bạch cầu bình thường",
                "values", List.of(Map.of("code", "WBC", "value", "7.2", "unit", "G/L", "refLow", "4.0", "refHigh", "10.0"))));
        assertThat(recLabRes.getStatus()).as(body(recLabRes)).isEqualTo(200);

        MockMultipartFile pdf = new MockMultipartFile("file", "kq.pdf", "application/pdf",
                "%PDF-1.4 fake lab result".getBytes(StandardCharsets.UTF_8));
        var uploadRes = mvc.perform(multipart("/api/doctor/lab-orders/" + activeLabId + "/file")
                        .file(pdf).header("Authorization", docA))
                .andReturn().getResponse();
        assertThat(uploadRes.getStatus()).as(body(uploadRes)).isEqualTo(200);

        // Ca chưa ký: bác sĩ B không phụ trách bị chặn 403 khi mở file CLS, bác sĩ A tải được 200
        assertThat(send(get("/api/doctor/lab-orders/" + activeLabId + "/file"), docB, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/doctor/lab-orders/" + activeLabId + "/file"), docA, null).getStatus()).isEqualTo(200);

        // 4. Lập kế hoạch theo dõi mạn tính trong phiên khám IN_PROGRESS (AC-16)
        var cpRes = send(post("/api/doctor/patients/" + patientId + "/care-plans"), docA, Map.of(
                "icd10Code", "I10",
                "thresholds", List.of(Map.of("metric", "BP_SYS", "warn", 140, "critical", 160)),
                "reminderTimes", List.of("07:00", "19:00")));
        assertThat(cpRes.getStatus()).as(body(cpRes)).isEqualTo(201);

        // 5. Kê đơn nháp có cảnh báo dị ứng + trùng hoạt chất (AC-19)
        var rxDraft = send(put("/api/doctor/visits/" + appt1 + "/prescription"), docA, Map.of(
                "items", List.of(
                        Map.of("drugId", drugAllergyId, "quantity", 10, "dosage", "Sáng 1 viên", "days", 5),
                        Map.of("drugId", drugDupId, "quantity", 10, "dosage", "Tối 1 viên", "days", 5))));
        assertThat(rxDraft.getStatus()).as(body(rxDraft)).isEqualTo(200);
        JsonNode rxNode = json.readTree(body(rxDraft));
        assertThat(rxNode.get("warnings").toString()).contains("ALLERGY", "DUPLICATE_INGREDIENT");

        // Điền đủ ICD-10 + chẩn đoán nhưng còn đơn nháp chưa ký → chặn complete 409 PRESCRIPTION_NOT_SIGNED (AC-17)
        assertThat(send(put("/api/doctor/visits/" + appt1 + "/record"), docA, Map.of(
                "symptoms", "Đau đầu",
                "icd10Code", "I10",
                "diagnosis", "Tăng huyết áp nguyên phát",
                "advice", "Hạn chế muối",
                "followUpDate", today.plusDays(14).toString())).getStatus()).isEqualTo(200);
        var blockedComplete = send(post("/api/doctor/visits/" + appt1 + "/complete"), docA, null);
        assertThat(blockedComplete.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(blockedComplete)).get("code").asText()).isEqualTo("PRESCRIPTION_NOT_SIGNED");

        // Ký đơn không có overrideReason khi đang có cảnh báo dị ứng → 409 (AC-19)
        var blockedSign = send(post("/api/doctor/visits/" + appt1 + "/prescription/sign"), docA, Map.of());
        assertThat(blockedSign.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(blockedSign)).get("code").asText()).isEqualTo("ALLERGY_OR_INTERACTION_WARNING");

        // Xóa đơn nháp rồi kê thuốc an toàn + ký số → sinh nationalRxCode, khóa sửa đơn & chặn chuyển phòng (AC-21, AC-22)
        assertThat(send(delete("/api/doctor/visits/" + appt1 + "/prescription"), docA, null).getStatus()).isEqualTo(204);
        assertThat(send(put("/api/doctor/visits/" + appt1 + "/prescription"), docA, Map.of(
                "items", List.of(Map.of("drugId", drugSafeId, "quantity", 14, "dosage", "Sáng 1, chiều 1", "days", 7))))
                .getStatus()).isEqualTo(200);
        // AI đang soát: ký phải kèm xác nhận (AC-14)
        var unreviewed = send(post("/api/doctor/visits/" + appt1 + "/prescription/sign"), docA, Map.of());
        assertThat(unreviewed.getStatus()).isEqualTo(409);
        assertThat(json.readTree(body(unreviewed)).get("code").asText()).isEqualTo("AI_REVIEW_NOT_DONE");
        var signRes = send(post("/api/doctor/visits/" + appt1 + "/prescription/sign"), docA,
                Map.of("confirmWithoutAi", true));
        assertThat(signRes.getStatus()).as(body(signRes)).isEqualTo(200);
        JsonNode signedRx = json.readTree(body(signRes));
        long rxId = signedRx.get("id").asLong();
        long rxItemId = signedRx.get("items").get(0).get("id").asLong();
        assertThat(signedRx.get("status").asText()).isEqualTo("SIGNED");
        assertThat(signedRx.get("nationalRxCode").asText()).startsWith("RX");

        // AI xong sau khi ký: kết quả của đơn nháp đã xóa bị bỏ, phát hiện của đơn đã ký hiện riêng (AC-10, AC-17)
        String reviewUrl = "/api/doctor/visits/" + appt1 + "/prescription/review";
        assertThat(json.readTree(body(send(get(reviewUrl), docA, null))).get("status").asText()).isEqualTo("PENDING");
        assertThat(send(get(reviewUrl), docB, null).getStatus()).isEqualTo(403);
        AI_GATE.countDown();
        JsonNode review = null;
        for (int i = 0; i < 100; i++) {
            review = json.readTree(body(send(get(reviewUrl), docA, null)));
            if (!review.get("status").asText().equals("PENDING")) break;
            Thread.sleep(100);
        }
        assertThat(review.get("status").asText()).isEqualTo("DONE");
        assertThat(review.get("signedWithoutAi").asBoolean()).isTrue();
        assertThat(review.get("lateFindings").get(0).get("message").asText()).isEqualTo(DRUG_SAFE + ": QA phát hiện");
        assertThat(send(post(reviewUrl), docA, null).getStatus()).isEqualTo(409);
        var pharmacistView = body(send(get("/api/pharmacy/prescriptions/" + rxId), duocsi, null));
        assertThat(pharmacistView).contains("QA phát hiện");

        assertThat(send(put("/api/doctor/visits/" + appt1 + "/prescription"), docA, Map.of(
                "items", List.of(Map.of("drugId", drugSafeId, "quantity", 5, "dosage", "Sáng 1", "days", 5))))
                .getStatus()).isEqualTo(409);
        assertThat(send(post("/api/doctor/appointments/" + appt1 + "/transfer"), docA,
                Map.of("doctorUserId", doctorBUserId, "reason", "Thử chuyển sau khi ký đơn")).getStatus()).isEqualTo(409);

        // 6. Dược sĩ đề xuất thuốc thay thế (DS1) → bác sĩ từ chối thiếu lý do bị 400, duyệt thành công (AC-23, AC-24)
        var subProp = send(post("/api/pharmacy/prescriptions/" + rxId + "/items/" + rxItemId + "/substitutions"), duocsi,
                Map.of("substituteDrugId", drugSafeId, "reason", "Đổi lô mới"));
        assertThat(subProp.getStatus()).as(body(subProp)).isEqualTo(200);

        assertThat(send(post("/api/doctor/prescriptions/" + rxId + "/items/" + rxItemId + "/substitute-decision"), docA,
                Map.of("approve", false, "note", "")).getStatus()).isEqualTo(400);

        var subApprove = send(post("/api/doctor/prescriptions/" + rxId + "/items/" + rxItemId + "/substitute-decision"), docA,
                Map.of("approve", true, "note", "Đồng ý đổi"));
        assertThat(subApprove.getStatus()).as(body(subApprove)).isEqualTo(200);
        assertThat(json.readTree(body(subApprove)).get("substituteStatus").asText()).isEqualTo("APPROVED");

        assertThat(send(post("/api/doctor/prescriptions/" + rxId + "/items/" + rxItemId + "/substitute-decision"), docA,
                Map.of("approve", true)).getStatus()).isEqualTo(409);

        // 7. Hoàn tất & ký bệnh án → DONE, khóa sửa bệnh án và CLS (AC-17)
        var completeRes = send(post("/api/doctor/visits/" + appt1 + "/complete"), docA, null);
        assertThat(completeRes.getStatus()).as(body(completeRes)).isEqualTo(200);
        assertThat(json.readTree(body(completeRes)).get("signedAt").isNull()).isFalse();
        assertThat(send(put("/api/doctor/lab-orders/" + activeLabId + "/result"), docA,
                Map.of("resultText", "Sửa sau khi ký")).getStatus()).isEqualTo(409);

        // 8. Lượt khám tái khám của cùng bệnh nhân → sao chép đơn cũ thành công (AC-20)
        var walkIn2Res = send(post("/api/reception/walk-in"), letan, Map.of(
                "workShiftId", allDayShiftId,
                "doctorUserId", doctorAUserId,
                "phone", PHONE_1,
                "patientId", patientId));
        assertThat(walkIn2Res.getStatus()).as(body(walkIn2Res)).isEqualTo(201);
        long appt2 = json.readTree(body(walkIn2Res)).get("id").asLong();
        assertThat(send(post("/api/doctor/appointments/" + appt2 + "/call"), docA, null).getStatus()).isEqualTo(200);
        JsonNode rxHist = json.readTree(body(send(get("/api/doctor/visits/" + appt2 + "/prescriptions/history"), docA, null)));
        assertThat(rxHist.size()).isGreaterThanOrEqualTo(1);
        var copyRes = send(post("/api/doctor/visits/" + appt2 + "/prescription/copy/" + rxId), docA, null);
        assertThat(copyRes.getStatus()).as(body(copyRes)).isEqualTo(200);
        assertThat(json.readTree(body(copyRes)).get("items").size()).isEqualTo(1);
        // Xóa đơn nháp và hoàn tất luôn ca 2 để không để lại IN_PROGRESS
        assertThat(send(delete("/api/doctor/visits/" + appt2 + "/prescription"), docA, null).getStatus()).isEqualTo(204);
        assertThat(send(put("/api/doctor/visits/" + appt2 + "/record"), docA,
                Map.of("icd10Code", "I10", "diagnosis", "Tái khám ổn định")).getStatus()).isEqualTo(200);
        assertThat(send(post("/api/doctor/visits/" + appt2 + "/complete"), docA, null).getStatus()).isEqualTo(200);

        // 9. Bác sĩ B tra cứu EMR theo Mã BN, xem hồ sơ + chi tiết bệnh án + file CLS + xuất trích sao → ghi đủ AuditLog (AC-25..AC-27)
        JsonNode emptySearch = json.readTree(body(send(get("/api/doctor/emr/patients").param("q", "KHONGTONTAI999"), docB, null)));
        assertThat(emptySearch.size()).isZero();

        JsonNode found = json.readTree(body(send(get("/api/doctor/emr/patients").param("q", patientCode), docB, null)));
        assertThat(found.size()).isEqualTo(1);

        var emrRes = send(get("/api/doctor/emr/patients/" + patientId), docB, null);
        assertThat(emrRes.getStatus()).isEqualTo(200);
        assertThat(json.readTree(body(emrRes)).get("visits").size()).isEqualTo(2);

        assertThat(send(get("/api/doctor/emr/records/" + appt1), docB, null).getStatus()).isEqualTo(200);
        assertThat(send(get("/api/doctor/lab-orders/" + activeLabId + "/file"), docB, null).getStatus()).isEqualTo(200);
        assertThat(send(post("/api/doctor/emr/records/" + appt1 + "/export"), docB, null).getStatus()).isEqualTo(200);

        Integer viewPatientLogs = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE user_id = ? AND action = 'RECORD_VIEW' AND entity = 'patient' AND entity_id = ?",
                Integer.class, doctorBUserId, patientId);
        Integer viewRecordLogs = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE user_id = ? AND action = 'RECORD_VIEW' AND entity = 'medical_record' AND entity_id = ?",
                Integer.class, doctorBUserId, appt1);
        Integer viewLabLogs = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE user_id = ? AND action = 'RECORD_VIEW' AND entity = 'lab_order' AND entity_id = ?",
                Integer.class, doctorBUserId, activeLabId);
        Integer exportLogs = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE user_id = ? AND action = 'RECORD_EXPORT' AND entity = 'medical_record' AND entity_id = ?",
                Integer.class, doctorBUserId, appt1);

        assertThat(viewPatientLogs).isEqualTo(1);
        assertThat(viewRecordLogs).isEqualTo(1);
        assertThat(viewLabLogs).isEqualTo(1);
        assertThat(exportLogs).isEqualTo(1);
    }

    private long createWalkIn(String receptionAuth, long doctorUserId, String phone, String fullName, String allergy) throws Exception {
        Map<String, Object> newPatient = allergy == null
                ? Map.of("fullName", fullName, "phone", phone, "gender", "Nam")
                : Map.of("fullName", fullName, "phone", phone, "gender", "Nam", "allergyNote", allergy);
        var res = send(post("/api/reception/walk-in"), receptionAuth, Map.of(
                "workShiftId", allDayShiftId,
                "doctorUserId", doctorUserId,
                "phone", phone,
                "newPatient", newPatient));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        return json.readTree(body(res)).get("id").asLong();
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req, String auth, Map<String, Object> body) throws Exception {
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
