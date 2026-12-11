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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.medischedule.QaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Kiểm thử tích hợp toàn bộ API màn Lễ tân (/api/reception/**) qua HTTP thật trên DB tạm qa_reception_desk.
 * Không gắn @Transactional trên lớp test để bắt đúng hành vi transaction và open-in-view: false.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReceptionDeskIntegrationTest extends QaIntegrationTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String DEMO_PASSWORD = "demo@123";
    private static final String PHONE_1 = "0978111222";
    private static final String PHONE_2 = "0978333444";
    private static final String ROOM_A = "QA-RCP-A";
    private static final String ROOM_B = "QA-RCP-B";
    private static final String SHIFT_NAME = "QA Ca Cả Ngày";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    LocalDate today = LocalDate.now(VN);
    LocalDate tomorrow = today.plusDays(1);
    long specialtyAId;
    long specialtyBId;
    long doctorAUserId;
    long doctorBUserId;
    long staffAId;
    long staffBId;
    long allDayShiftId;

    @BeforeEach
    void setUp() {
        var spIds = jdbc.queryForList("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 2", Long.class);
        specialtyAId = spIds.get(0);
        specialtyBId = spIds.size() > 1 ? spIds.get(1) : specialtyAId;
        jdbc.update("UPDATE specialty SET slot_minutes = 15 WHERE id IN (?, ?)", specialtyAId, specialtyBId);

        jdbc.update("INSERT INTO room (name, specialty_id, active) VALUES (?, ?, TRUE) ON CONFLICT (name) DO UPDATE SET active = TRUE, specialty_id = EXCLUDED.specialty_id",
                ROOM_A, specialtyAId);
        jdbc.update("INSERT INTO room (name, specialty_id, active) VALUES (?, ?, TRUE) ON CONFLICT (name) DO UPDATE SET active = TRUE, specialty_id = EXCLUDED.specialty_id",
                ROOM_B, specialtyBId);

        doctorAUserId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'bacsi'", Long.class);
        jdbc.update("UPDATE users SET enabled = TRUE WHERE id = ?", doctorAUserId);
        jdbc.update("INSERT INTO staff (user_id, full_name, specialty_id, active) SELECT id, full_name, ?, TRUE FROM users WHERE id = ? "
                + "ON CONFLICT (user_id) DO UPDATE SET specialty_id = EXCLUDED.specialty_id, active = TRUE", specialtyAId, doctorAUserId);
        staffAId = jdbc.queryForObject("SELECT id FROM staff WHERE user_id = ?", Long.class, doctorAUserId);

        // Lấy bác sĩ hoạt động thứ hai trong hệ thống (từ V9) để kiểm thử đổi bác sĩ
        doctorBUserId = jdbc.queryForObject("""
                SELECT u.id FROM users u JOIN roles r ON r.id = u.role_id
                WHERE r.code = 'DOCTOR' AND u.id <> ? ORDER BY u.id LIMIT 1
                """, Long.class, doctorAUserId);
        jdbc.update("UPDATE users SET enabled = TRUE WHERE id = ?", doctorBUserId);
        jdbc.update("INSERT INTO staff (user_id, full_name, specialty_id, active) SELECT id, full_name, ?, TRUE FROM users WHERE id = ? "
                + "ON CONFLICT (user_id) DO UPDATE SET specialty_id = EXCLUDED.specialty_id, active = TRUE", specialtyBId, doctorBUserId);
        staffBId = jdbc.queryForObject("SELECT id FROM staff WHERE user_id = ?", Long.class, doctorBUserId);

        // Tạo một ca làm việc mở xuyên ngày (00:00 → 23:59) để test chạy ở mọi thời điểm trong ngày đều còn ca mở
        jdbc.update("""
                INSERT INTO work_shift (name, start_time, end_time, color, active)
                VALUES (?, TIME '00:00', TIME '23:59', '#0ea5e9', TRUE)
                ON CONFLICT ((lower(name))) DO UPDATE SET start_time = TIME '00:00', end_time = TIME '23:59', active = TRUE
                """, SHIFT_NAME);
        allDayShiftId = jdbc.queryForObject("SELECT id FROM work_shift WHERE lower(name) = lower(?)", Long.class, SHIFT_NAME);

        cleanUp();
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                today, allDayShiftId, doctorAUserId);
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                today, allDayShiftId, doctorBUserId);
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                tomorrow, allDayShiftId, doctorBUserId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("""
                DELETE FROM notification
                WHERE type IN ('APPOINTMENT_RESCHEDULED', 'APPOINTMENT_REASSIGNED', 'APPOINTMENT_CANCELLED',
                               'DOCTOR_REQUEST_SCHEDULED', 'DOCTOR_REQUEST_REJECTED')
                """);
        jdbc.update("DELETE FROM doctor_request WHERE phone IN (?, ?)", PHONE_1, PHONE_2);
        jdbc.update("DELETE FROM appointment WHERE booker_phone IN (?, ?) OR work_shift_id = ?", PHONE_1, PHONE_2, allDayShiftId);
        jdbc.update("DELETE FROM patient WHERE phone IN (?, ?)", PHONE_1, PHONE_2);
        jdbc.update("DELETE FROM shift WHERE work_shift_id = ?", allDayShiftId);
        jdbc.update("DELETE FROM work_assignment WHERE work_shift_id = ?", allDayShiftId);
    }

    @Test
    void roleAccessControlBlocksDoctorAndPatientOnAllReceptionDeskEndpoints() throws Exception {
        String bacsi = bearer("bacsi");
        String benhnhan = bearer("benhnhan");

        assertThat(send(get("/api/reception/queue"), bacsi, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/reception/doctor-requests"), benhnhan, null).getStatus()).isEqualTo(403);
        assertThat(send(post("/api/reception/walk-in"), bacsi,
                Map.of("workShiftId", allDayShiftId, "doctorUserId", doctorAUserId, "phone", PHONE_1)).getStatus())
                .isEqualTo(403);
        assertThat(send(get("/api/reception/queue"), null, null).getStatus()).isEqualTo(401);
    }

    @Test
    void checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow() throws Exception {
        String letan = bearer("letan");

        // 1. Lấy 2 slot còn trống của bác sĩ A hôm nay (includeCurrent=true)
        var gridA = json.readTree(body(send(get("/api/reception/slots")
                .param("date", today.toString())
                .param("workShiftId", String.valueOf(allDayShiftId))
                .param("doctorUserId", String.valueOf(doctorAUserId))
                .param("includeCurrent", "true"), letan, null)));
        assertThat(gridA.get("slots").size()).isGreaterThanOrEqualTo(2);
        String slot1 = gridA.get("slots").get(gridA.get("slots").size() - 2).get("time").asText().substring(0, 5);
        String slot2 = gridA.get("slots").get(gridA.get("slots").size() - 1).get("time").asText().substring(0, 5);

        // 2. Đặt 1 lịch chưa chỉ định bác sĩ (AC-05) cho hôm nay
        Map<String, Object> unassignedReq = new LinkedHashMap<>();
        unassignedReq.put("date", today.toString());
        unassignedReq.put("workShiftId", allDayShiftId);
        unassignedReq.put("specialtyId", specialtyAId);
        unassignedReq.put("phone", PHONE_1);
        unassignedReq.put("newPatient", Map.of("fullName", "Lê Thị Chưa Xếp", "gender", "Nữ"));
        var unassignedRes = send(post("/api/reception/appointments"), letan, unassignedReq);
        assertThat(unassignedRes.getStatus()).as(body(unassignedRes)).isEqualTo(201);
        long unassignedId = json.readTree(body(unassignedRes)).get("id").asLong();

        // 3. Check-in lịch chưa chỉ định: gán bác sĩ A + slot1 + bổ sung CCCD, BHYT, dị ứng → STT #1, designated = false
        Map<String, Object> checkInBody = Map.of(
                "doctorUserId", doctorAUserId,
                "startTime", slot1,
                "patient", Map.of(
                        "fullName", "Lê Thị Chưa Xếp",
                        "phone", PHONE_1,
                        "gender", "Nữ",
                        "nationalId", "001199001122",
                        "bhytNumber", "dn4010123456789",
                        "allergyNote", "Penicillin"
                )
        );
        var checked1Res = send(post("/api/reception/appointments/" + unassignedId + "/check-in"), letan, checkInBody);
        assertThat(checked1Res.getStatus()).as(body(checked1Res)).isEqualTo(200);
        JsonNode checked1 = json.readTree(body(checked1Res));
        assertThat(checked1.get("status").asText()).isEqualTo("CHECKED_IN");
        assertThat(checked1.get("queueNumber").asInt()).isEqualTo(1);
        assertThat(checked1.get("designated").asBoolean()).isFalse();
        assertThat(checked1.get("allergyNote").asText()).isEqualTo("Penicillin");

        // 4. Tiếp nhận khách vãng lai (Walk-in) cùng SĐT tạo hồ sơ người thân mới → STT #2, không đè hồ sơ cũ (AC-09)
        Map<String, Object> walkInBody = Map.of(
                "workShiftId", allDayShiftId,
                "doctorUserId", doctorAUserId,
                "phone", PHONE_1,
                "newPatient", Map.of("fullName", "Con Của Chị Lê", "phone", PHONE_1, "gender", "Nam")
        );
        var walkInRes = send(post("/api/reception/walk-in"), letan, walkInBody);
        assertThat(walkInRes.getStatus()).as(body(walkInRes)).isEqualTo(201);
        JsonNode walkIn = json.readTree(body(walkInRes));
        assertThat(walkIn.get("channel").asText()).isEqualTo("WALK_IN");
        assertThat(walkIn.get("status").asText()).isEqualTo("CHECKED_IN");
        assertThat(walkIn.get("queueNumber").asInt()).isEqualTo(2);
        assertThat(walkIn.get("patientId").asLong()).isNotEqualTo(checked1.get("patientId").asLong());

        // Kiểm tra trùng CCCD bị chặn 409 NATIONAL_ID_EXISTS (AC-12)
        var dupCccd = send(put("/api/reception/patients/" + walkIn.get("patientId").asLong()), letan, Map.of(
                "fullName", "Con Của Chị Lê",
                "phone", PHONE_1,
                "nationalId", "001199001122"
        ));
        assertThat(dupCccd.getStatus()).isEqualTo(409);
        assertThat(body(dupCccd)).contains("NATIONAL_ID_EXISTS");

        // 5. Lùi checked_in_at của bệnh nhân #1 về 40 phút trước để kiểm chứng cờ cảnh báo chờ lâu (AC-16, AC-17)
        jdbc.update("UPDATE appointment SET checked_in_at = now() - interval '40 minutes' WHERE id = ?", unassignedId);
        var queueRes = json.readTree(body(send(get("/api/reception/queue").param("workShiftId", String.valueOf(allDayShiftId)), letan, null)));
        JsonNode cardA = null;
        for (JsonNode c : queueRes) {
            if (c.get("doctorUserId").asLong() == doctorAUserId) cardA = c;
        }
        assertThat(cardA).isNotNull();
        assertThat(cardA.get("waitingCount").asInt()).isEqualTo(2);
        assertThat(cardA.get("items").get(0).get("waitWarning").asBoolean()).isTrue();
        assertThat(cardA.get("items").get(0).get("allergyNote").asText()).isEqualTo("Penicillin");

        // 6. Đổi bác sĩ cho lượt đặt trước #1 sang bác sĩ B (cần chọn slot trống của B) → STT mới #1 ở bác sĩ B (AC-19)
        var gridB = json.readTree(body(send(get("/api/reception/slots")
                .param("date", today.toString())
                .param("workShiftId", String.valueOf(allDayShiftId))
                .param("doctorUserId", String.valueOf(doctorBUserId))
                .param("includeCurrent", "true"), letan, null)));
        String slotB = gridB.get("slots").get(gridB.get("slots").size() - 1).get("time").asText().substring(0, 5);

        var reassignRes = send(post("/api/reception/appointments/" + unassignedId + "/reassign"), letan,
                Map.of("doctorUserId", doctorBUserId, "startTime", slotB));
        assertThat(reassignRes.getStatus()).as(body(reassignRes)).isEqualTo(200);
        assertThat(json.readTree(body(reassignRes)).get("queueNumber").asInt()).isEqualTo(1);

        // Slot1 cũ ở bác sĩ A đã được giải phóng, đặt mới vào slot2/slot1 đều hợp lệ; khách vãng lai xin về hủy được (AC-15)
        var leaveRes = send(post("/api/reception/appointments/" + walkIn.get("id").asLong() + "/cancel"), letan,
                Map.of("reason", "Khách có việc gấp xin về"));
        assertThat(leaveRes.getStatus()).isEqualTo(200);
        assertThat(json.readTree(body(leaveRes)).get("status").asText()).isEqualTo("CANCELLED");

        // Lọc danh sách theo workShiftId (AC-03 / TL Action Item #1)
        var byShift = json.readTree(body(send(get("/api/reception/appointments")
                .param("from", today.toString())
                .param("to", today.toString())
                .param("workShiftId", String.valueOf(allDayShiftId)), letan, null)));
        assertThat(byShift.get("page").get("totalElements").asLong()).isGreaterThanOrEqualTo(2);
    }

    /**
     * remove-patient-relatives AC-13/14/15: lịch hôm nay chưa có hồ sơ (đặt hộ không SĐT) hiện trong danh sách với
     * patientId null; check-in thiếu thông tin → 400 PATIENT_REQUIRED; trùng SĐT + họ tên → dùng lại hồ sơ, không trùng →
     * tạo hồ sơ mới; lịch thành CHECKED_IN có patient_id.
     */
    @Test
    void checkInAppointmentWithoutProfileAttachesReusedOrNewProfile() throws Exception {
        String letan = bearer("letan");
        var grid = json.readTree(body(send(get("/api/reception/slots")
                .param("date", today.toString())
                .param("workShiftId", String.valueOf(allDayShiftId))
                .param("doctorUserId", String.valueOf(doctorAUserId))
                .param("includeCurrent", "true"), letan, null)));
        assertThat(grid.get("slots").size()).isGreaterThanOrEqualTo(2);
        String slot1 = grid.get("slots").get(grid.get("slots").size() - 2).get("time").asText().substring(0, 5);
        String slot2 = grid.get("slots").get(grid.get("slots").size() - 1).get("time").asText().substring(0, 5);

        // Hồ sơ có sẵn cùng SĐT; lịch hôm nay đổi thành "chưa có hồ sơ" như lịch đặt hộ không SĐT (đặt web chỉ cho ngày tới)
        long existing = jdbc.queryForObject("""
                INSERT INTO patient (patient_code, full_name, phone, source)
                VALUES ('TMP-QA-NOPROF', 'Phạm Bé Na', ?, 'GUEST') RETURNING id""", Long.class, PHONE_1);
        JsonNode first = noProfileAppointmentToday(letan, "Bé Na");
        long firstId = first.get("id").asLong();

        // Danh sách tiếp đón: lịch không hồ sơ, patientId null, patientName = họ tên ghi trên lịch (AC-13)
        JsonNode page = json.readTree(body(send(get("/api/reception/appointments")
                .param("from", today.toString()).param("to", today.toString())
                .param("q", first.get("bookingCode").asText()), letan, null)));
        JsonNode row = page.get("content").get(0);
        assertThat(row.get("id").asLong()).isEqualTo(firstId);
        assertThat(row.get("patientId").isNull()).isTrue();
        assertThat(row.get("patientCode").isNull()).isTrue();
        assertThat(row.get("patientName").asText()).isEqualTo("Bé Na");
        assertThat(row.get("phone").asText()).isEqualTo(PHONE_1);

        // Không gửi patient → 400 PATIENT_REQUIRED, lịch giữ nguyên (AC-15)
        var missing = send(post("/api/reception/appointments/" + firstId + "/check-in"), letan,
                Map.of("doctorUserId", doctorAUserId, "startTime", slot1));
        assertThat(missing.getStatus()).as(body(missing)).isEqualTo(400);
        assertThat(json.readTree(body(missing)).get("code").asText()).isEqualTo("PATIENT_REQUIRED");
        assertThat(jdbc.queryForObject("SELECT status FROM appointment WHERE id = ?", String.class, firstId))
                .isEqualTo("BOOKED");

        // Trùng SĐT + họ tên (khác hoa/thường, khoảng trắng) → dùng lại hồ sơ có sẵn, cập nhật thông tin vừa nhập (AC-14)
        var reused = send(post("/api/reception/appointments/" + firstId + "/check-in"), letan, Map.of(
                "doctorUserId", doctorAUserId, "startTime", slot1,
                "patient", Map.of("fullName", " phạm  bé na ", "phone", PHONE_1, "gender", "Nữ", "allergyNote", "Tôm")));
        assertThat(reused.getStatus()).as(body(reused)).isEqualTo(200);
        JsonNode r1 = json.readTree(body(reused));
        assertThat(r1.get("status").asText()).isEqualTo("CHECKED_IN");
        assertThat(r1.get("patientId").asLong()).isEqualTo(existing);
        assertThat(r1.get("queueNumber").asInt()).isPositive();
        Map<String, Object> a1 = jdbc.queryForMap("SELECT patient_id, patient_name FROM appointment WHERE id = ?", firstId);
        assertThat(((Number) a1.get("patient_id")).longValue()).isEqualTo(existing);
        assertThat(a1.get("patient_name")).isNull();
        assertThat(jdbc.queryForObject("SELECT allergy_note FROM patient WHERE id = ?", String.class, existing))
                .isEqualTo("Tôm");

        // Không trùng họ tên → tạo hồ sơ mới nguồn RECEPTION, không gắn tài khoản (AC-14)
        long patientsBefore = jdbc.queryForObject("SELECT count(*) FROM patient WHERE phone = ?", Long.class, PHONE_1);
        long secondId = noProfileAppointmentToday(letan, "Bé Mới").get("id").asLong();
        var created = send(post("/api/reception/appointments/" + secondId + "/check-in"), letan, Map.of(
                "doctorUserId", doctorAUserId, "startTime", slot2,
                "patient", Map.of("fullName", "Bé Mới", "phone", PHONE_1, "gender", "Nam")));
        assertThat(created.getStatus()).as(body(created)).isEqualTo(200);
        JsonNode r2 = json.readTree(body(created));
        assertThat(r2.get("status").asText()).isEqualTo("CHECKED_IN");
        long newPatient = r2.get("patientId").asLong();
        assertThat(newPatient).isNotEqualTo(existing);
        Map<String, Object> p = jdbc.queryForMap("SELECT owner_user_id, source, full_name, patient_code FROM patient "
                + "WHERE id = ?", newPatient);
        assertThat(p.get("owner_user_id")).isNull();
        assertThat(p.get("source")).isEqualTo("RECEPTION");
        assertThat(p.get("full_name")).isEqualTo("Bé Mới");
        assertThat((String) p.get("patient_code")).startsWith("BN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient WHERE phone = ?", Long.class, PHONE_1))
                .isEqualTo(patientsBefore + 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE id IN (?, ?) AND patient_id IS NULL",
                Long.class, firstId, secondId)).isZero();
    }

    /** remove-patient-relatives AC-16: lịch chưa có hồ sơ hủy / đánh dấu không đến được mà không cần hồ sơ. */
    @Test
    void appointmentWithoutProfileCanBeCancelledOrMarkedNoShow() throws Exception {
        String letan = bearer("letan");
        long cancelId = noProfileAppointmentToday(letan, "Bé Hủy").get("id").asLong();
        var cancel = send(post("/api/reception/appointments/" + cancelId + "/cancel"), letan, Map.of("reason", "Gia đình báo hủy"));
        assertThat(cancel.getStatus()).as(body(cancel)).isEqualTo(200);
        assertThat(json.readTree(body(cancel)).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(json.readTree(body(cancel)).get("patientName").asText()).isEqualTo("Bé Hủy");

        long noShowId = noProfileAppointmentToday(letan, "Bé Vắng").get("id").asLong();
        var noShow = send(post("/api/reception/appointments/" + noShowId + "/no-show"), letan, null);
        assertThat(noShow.getStatus()).as(body(noShow)).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT status FROM appointment WHERE id = ?", String.class, noShowId))
                .isEqualTo("NO_SHOW");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment WHERE id IN (?, ?) AND patient_id IS NULL",
                Long.class, cancelId, noShowId)).isEqualTo(2L);
    }

    /** Lịch hôm nay chưa xếp bác sĩ (ca cả ngày), rồi bỏ hồ sơ, chỉ giữ họ tên — dạng lịch đặt hộ không SĐT. */
    private JsonNode noProfileAppointmentToday(String letan, String name) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("date", today.toString());
        req.put("workShiftId", allDayShiftId);
        req.put("specialtyId", specialtyAId);
        req.put("phone", PHONE_1);
        req.put("newPatient", Map.of("fullName", "QA Hồ Sơ Tạm " + name, "gender", "Nữ"));
        var res = send(post("/api/reception/appointments"), letan, req);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(201);
        JsonNode created = json.readTree(body(res));
        long tmp = created.get("patientId").asLong();
        jdbc.update("UPDATE appointment SET patient_id = NULL, patient_name = ? WHERE id = ?", name,
                created.get("id").asLong());
        jdbc.update("DELETE FROM patient WHERE id = ?", tmp);
        return created;
    }

    @Test
    void noShowAndDoctorRequestScheduleAndRejectFlow() throws Exception {
        String letan = bearer("letan");

        // 1. Tạo lịch chưa xếp giờ hôm nay (ca đã bắt đầu từ 00:00) → đánh dấu NO_SHOW thành công & chặn check-in lại (AC-06, AC-13)
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("date", today.toString());
        req.put("workShiftId", allDayShiftId);
        req.put("phone", PHONE_2);
        req.put("newPatient", Map.of("fullName", "Phạm Văn Vắng", "gender", "Nam"));
        long apptId = json.readTree(body(send(post("/api/reception/appointments"), letan, req))).get("id").asLong();

        var noShow = send(post("/api/reception/appointments/" + apptId + "/no-show"), letan, null);
        assertThat(noShow.getStatus()).as(body(noShow)).isEqualTo(200);
        assertThat(json.readTree(body(noShow)).get("status").asText()).isEqualTo("NO_SHOW");
        assertThat(send(post("/api/reception/appointments/" + apptId + "/check-in"), letan, Map.of()).getStatus()).isEqualTo(409);

        // 2. Khách gửi 2 yêu cầu đặt bác sĩ trên API public cho ngày mai (bác sĩ A chưa phân ca ngày mai, bác sĩ B đã phân ca)
        var pub1 = send(post("/api/public/doctor-requests"), null, Map.of(
                "doctorUserId", doctorAUserId,
                "date", tomorrow.toString(),
                "workShiftId", allDayShiftId,
                "fullName", "Khách Yêu Cầu 1",
                "phone", PHONE_2,
                "symptoms", "Đau đầu 2 ngày"
        ));
        assertThat(pub1.getStatus()).as(body(pub1)).isEqualTo(201);
        long req1Id = json.readTree(body(pub1)).get("id").asLong();

        var pub2 = send(post("/api/public/doctor-requests"), null, Map.of(
                "doctorUserId", doctorBUserId,
                "date", tomorrow.toString(),
                "workShiftId", allDayShiftId,
                "fullName", "Khách Yêu Cầu 2",
                "phone", PHONE_2,
                "symptoms", "Mất ngủ"
        ));
        assertThat(pub2.getStatus()).as(body(pub2)).isEqualTo(201);
        long req2Id = json.readTree(body(pub2)).get("id").asLong();

        // Kiểm tra badge pending-count >= 2 (AC-01)
        long countBefore = json.readTree(body(send(get("/api/reception/doctor-requests/pending-count"), letan, null)))
                .get("count").asLong();
        assertThat(countBefore).isGreaterThanOrEqualTo(2);

        // 3. Xếp lịch yêu cầu #1 nhưng đổi sang bác sĩ B (vì bác sĩ A không trực ngày mai — AC-22)
        var schedRes = send(post("/api/reception/doctor-requests/" + req1Id + "/schedule"), letan, Map.of(
                "date", tomorrow.toString(),
                "workShiftId", allDayShiftId,
                "doctorUserId", doctorBUserId,
                "startTime", LocalTime.of(8, 0).toString(),
                "phone", PHONE_2,
                "newPatient", Map.of("fullName", "Khách Yêu Cầu 1", "gender", "Nữ")
        ));
        assertThat(schedRes.getStatus()).as(body(schedRes)).isEqualTo(201);
        JsonNode scheduled = json.readTree(body(schedRes));
        assertThat(scheduled.get("status").asText()).isEqualTo("SCHEDULED");
        long createdApptId = scheduled.get("appointmentId").asLong();

        // Đồng bộ symptoms + designationFee theo khoa bác sĩ B vào appointment vừa tạo từ doctor_request
        assertThat(jdbc.queryForObject("SELECT symptoms FROM appointment WHERE id = ?", String.class, createdApptId))
                .isEqualTo("Đau đầu 2 ngày");
        assertThat(jdbc.queryForObject("SELECT designation_fee FROM appointment WHERE id = ?", java.math.BigDecimal.class, createdApptId))
                .isGreaterThanOrEqualTo(java.math.BigDecimal.ZERO);

        // Hủy lịch hẹn vừa tạo sau đó → trạng thái doctor_request vẫn giữ nguyên SCHEDULED (AC-22)
        assertThat(send(post("/api/reception/appointments/" + createdApptId + "/cancel"), letan,
                Map.of("reason", "Khách dời sang tuần sau")).getStatus()).isEqualTo(200);
        String statusAfterCancel = jdbc.queryForObject("SELECT status FROM doctor_request WHERE id = ?", String.class, req1Id);
        assertThat(statusAfterCancel).isEqualTo("SCHEDULED");

        // 4. Từ chối yêu cầu #2 kèm lý do bắt buộc (AC-24)
        var rejRes = send(post("/api/reception/doctor-requests/" + req2Id + "/reject"), letan,
                Map.of("reason", "Không liên lạc được với khách sau 3 cuộc gọi"));
        assertThat(rejRes.getStatus()).isEqualTo(200);
        assertThat(json.readTree(body(rejRes)).get("status").asText()).isEqualTo("REJECTED");
    }

    @Test
    void receptionActionsDeliverInAppNotificationsToPatientBell() throws Exception {
        String letan = bearer("letan");
        String benhnhan = bearer("benhnhan");
        Long bnUserId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'benhnhan'", Long.class);
        String oldPhone = jdbc.queryForObject("SELECT phone FROM users WHERE id = ?", String.class, bnUserId);
        String bnPhone = "0978999111";
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", bnPhone, bnUserId);
        jdbc.update("DELETE FROM doctor_request WHERE booker_user_id = ?", bnUserId);
        jdbc.update("DELETE FROM appointment WHERE booked_by_user_id = ? OR booker_phone = ?", bnUserId, bnPhone);

        try {
            // 1. Bệnh nhân gửi 2 yêu cầu bác sĩ qua đúng endpoint /api/doctor-requests
            var req1Res = send(post("/api/doctor-requests"), benhnhan, Map.of(
                    "doctorUserId", doctorBUserId, "date", tomorrow.toString(), "workShiftId", allDayShiftId));
            assertThat(req1Res.getStatus()).as(body(req1Res)).isEqualTo(201);
            long r1 = json.readTree(body(req1Res)).get("id").asLong();

            var req2Res = send(post("/api/doctor-requests"), benhnhan, Map.of(
                    "doctorUserId", doctorAUserId, "date", today.toString(), "workShiftId", allDayShiftId));
            assertThat(req2Res.getStatus()).as(body(req2Res)).isEqualTo(201);
            long r2 = json.readTree(body(req2Res)).get("id").asLong();

            // 2. Lấy slot của bác sĩ B ngày mai
            var slotsTom = json.readTree(body(send(get("/api/reception/slots").param("date", tomorrow.toString())
                    .param("workShiftId", String.valueOf(allDayShiftId)).param("doctorUserId", String.valueOf(doctorBUserId)), letan, null)))
                    .get("slots");
            String slotT1 = slotsTom.get(0).get("time").asText().substring(0, 5);
            String slotT2 = slotsTom.get(1).get("time").asText().substring(0, 5);

            var sched = send(post("/api/reception/doctor-requests/" + r1 + "/schedule"), letan, Map.of(
                    "date", tomorrow.toString(), "workShiftId", allDayShiftId, "doctorUserId", doctorBUserId,
                    "startTime", slotT1, "phone", bnPhone,
                    "newPatient", Map.of("fullName", "Bệnh nhân Demo", "gender", "Nam")));
            assertThat(sched.getStatus()).as(body(sched)).isEqualTo(201);
            long appt1 = json.readTree(body(sched)).get("appointmentId").asLong();

            assertThat(send(post("/api/reception/doctor-requests/" + r2 + "/reject"), letan,
                    Map.of("reason", "Bác sĩ nghỉ đột xuất")).getStatus()).isEqualTo(200);

            // 3. Lễ tân đổi lịch appt1 → slotT2, rồi hủy appt1
            assertThat(send(post("/api/reception/appointments/" + appt1 + "/reschedule"), letan, Map.of(
                    "date", tomorrow.toString(), "workShiftId", allDayShiftId, "doctorUserId", doctorBUserId,
                    "startTime", slotT2)).getStatus()).isEqualTo(200);
            assertThat(send(post("/api/reception/appointments/" + appt1 + "/cancel"), letan,
                    Map.of("reason", "Phòng khám bảo trì")).getStatus()).isEqualTo(200);

            // 4. Bệnh nhân đặt lịch hôm nay qua /api/bookings (với bác sĩ A), check-in rồi đổi sang bác sĩ B
            var webBookRes = send(post("/api/bookings"), benhnhan, Map.of(
                    "date", today.toString(), "workShiftId", allDayShiftId, "doctorUserId", doctorAUserId));
            assertThat(webBookRes.getStatus()).as(body(webBookRes)).isEqualTo(201);
            String code2 = json.readTree(body(webBookRes)).get("bookingCode").asText();
            long appt2 = jdbc.queryForObject("SELECT id FROM appointment WHERE booking_code = ?", Long.class, code2);

            var slotsNowB = json.readTree(body(send(get("/api/reception/slots").param("date", today.toString())
                    .param("workShiftId", String.valueOf(allDayShiftId)).param("doctorUserId", String.valueOf(doctorBUserId))
                    .param("includeCurrent", "true"), letan, null))).get("slots");
            String slotB = slotsNowB.get(slotsNowB.size() - 1).get("time").asText().substring(0, 5);

            assertThat(send(post("/api/reception/appointments/" + appt2 + "/check-in"), letan, Map.of()).getStatus()).isEqualTo(200);
            assertThat(send(post("/api/reception/appointments/" + appt2 + "/reassign"), letan, Map.of(
                    "doctorUserId", doctorBUserId, "startTime", slotB)).getStatus()).isEqualTo(200);

            // 5. Hộp thư bệnh nhân nhận đủ cả 5 loại thông báo từ V40
            var inbox = json.readTree(body(send(get("/api/patient/notifications").param("size", "20"), benhnhan, null)));
            var types = new java.util.HashSet<String>();
            for (JsonNode item : inbox.get("content")) {
                types.add(item.get("type").asText());
            }
            assertThat(types).contains(
                    "DOCTOR_REQUEST_SCHEDULED",
                    "DOCTOR_REQUEST_REJECTED",
                    "APPOINTMENT_RESCHEDULED",
                    "APPOINTMENT_CANCELLED",
                    "APPOINTMENT_REASSIGNED"
            );
        } finally {
            jdbc.update("DELETE FROM doctor_request WHERE booker_user_id = ?", bnUserId);
            jdbc.update("DELETE FROM appointment WHERE booked_by_user_id = ? OR booker_phone = ?", bnUserId, bnPhone);
            jdbc.update("DELETE FROM patient WHERE phone = ?", bnPhone);
            jdbc.update("UPDATE users SET phone = ? WHERE id = ?", oldPhone, bnUserId);
        }
    }

    @Test
    void receptionPatientsSearchCreateAndAppointmentHistory() throws Exception {
        String letan = bearer("letan");
        String bacsi = bearer("bacsi");
        String benhnhan = bearer("benhnhan");
        String uniquePhone = "0978666777";
        String uniqueCccd = "079299887766";

        assertThat(send(get("/api/reception/patients/search").param("q", "An"), null, null).getStatus()).isEqualTo(401);
        assertThat(send(post("/api/reception/patients"), null,
                Map.of("fullName", "X", "phone", uniquePhone)).getStatus()).isEqualTo(401);
        assertThat(send(get("/api/reception/patients/1/appointments"), null, null).getStatus()).isEqualTo(401);
        assertThat(send(get("/api/reception/patients/search"), bacsi, null).getStatus()).isEqualTo(403);
        assertThat(send(post("/api/reception/patients"), benhnhan,
                Map.of("fullName", "X", "phone", uniquePhone)).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/reception/patients/1/appointments"), bacsi, null).getStatus()).isEqualTo(403);
        assertThat(send(get("/api/reception/patients/1/appointments"), benhnhan, null).getStatus()).isEqualTo(403);

        Long createdId = null;
        Long mergedId = null;
        try {
            var createRes = send(post("/api/reception/patients"), letan, Map.of(
                    "fullName", "Trần Minh Tâm",
                    "phone", uniquePhone,
                    "nationalId", uniqueCccd,
                    "gender", "Nam",
                    "allergyNote", "Aspirin"
            ));
            assertThat(createRes.getStatus()).as(body(createRes)).isEqualTo(201);
            JsonNode created = json.readTree(body(createRes));
            createdId = created.get("id").asLong();
            String patientCode = created.get("patientCode").asText();
            assertThat(patientCode).startsWith("BN");

            // Trùng CCCD khi tạo hồ sơ mới bị từ chối 409 NATIONAL_ID_EXISTS
            var dupRes = send(post("/api/reception/patients"), letan, Map.of(
                    "fullName", "Người Trùng CCCD",
                    "phone", "0978666778",
                    "nationalId", uniqueCccd
            ));
            assertThat(dupRes.getStatus()).isEqualTo(409);
            assertThat(body(dupRes)).contains("NATIONAL_ID_EXISTS");

            // Hồ sơ đã gộp (merged_into_id IS NOT NULL) bị loại khỏi tìm kiếm
            mergedId = jdbc.queryForObject("""
                    INSERT INTO patient (patient_code, full_name, phone, source, merged_into_id)
                    VALUES ('TMP-QA-MERGED', 'Trần Minh Tâm Đã Gộp', ?, 'RECEPTION', ?) RETURNING id""",
                    Long.class, uniquePhone, createdId);

            var byName = json.readTree(body(send(get("/api/reception/patients/search").param("q", "Minh Tâm"), letan, null)));
            assertThat(byName.get("page").get("totalElements").asLong()).isEqualTo(1);
            assertThat(byName.get("content").get(0).get("id").asLong()).isEqualTo(createdId);

            var byPhone = json.readTree(body(send(get("/api/reception/patients/search").param("q", uniquePhone), letan, null)));
            assertThat(byPhone.get("page").get("totalElements").asLong()).isEqualTo(1);

            var byCode = json.readTree(body(send(get("/api/reception/patients/search").param("q", patientCode), letan, null)));
            assertThat(byCode.get("page").get("totalElements").asLong()).isEqualTo(1);

            var byCccd = json.readTree(body(send(get("/api/reception/patients/search").param("q", uniqueCccd), letan, null)));
            assertThat(byCccd.get("page").get("totalElements").asLong()).isEqualTo(1);

            var walkIn = send(post("/api/reception/walk-in"), letan, Map.of(
                    "workShiftId", allDayShiftId,
                    "doctorUserId", doctorAUserId,
                    "phone", uniquePhone,
                    "patientId", createdId,
                    "symptoms", "Ho khan"
            ));
            assertThat(walkIn.getStatus()).as(body(walkIn)).isEqualTo(201);
            String bookingCode = json.readTree(body(walkIn)).get("bookingCode").asText();

            var histRes = send(get("/api/reception/patients/" + createdId + "/appointments")
                    .param("page", "0").param("size", "10"), letan, null);
            assertThat(histRes.getStatus()).as(body(histRes)).isEqualTo(200);
            JsonNode hist = json.readTree(body(histRes));
            assertThat(hist.get("page").get("totalElements").asLong()).isEqualTo(1);
            assertThat(hist.get("content").get(0).get("bookingCode").asText()).isEqualTo(bookingCode);
            assertThat(hist.get("content").get(0).get("symptoms").asText()).isEqualTo("Ho khan");

            var missing = send(get("/api/reception/patients/999999999/appointments"), letan, null);
            assertThat(missing.getStatus()).isEqualTo(404);
            assertThat(body(missing)).contains("PATIENT_NOT_FOUND");
        } finally {
            if (createdId != null) {
                jdbc.update("DELETE FROM appointment WHERE patient_id = ?", createdId);
            }
            if (mergedId != null) {
                jdbc.update("DELETE FROM patient WHERE id = ?", mergedId);
            }
            if (createdId != null) {
                jdbc.update("DELETE FROM patient WHERE id = ?", createdId);
            }
            jdbc.update("DELETE FROM patient WHERE phone = ?", uniquePhone);
        }
    }

    @Test
    void reorderQueueAndDoctorSyncFieldsAndNotificationsWorkEndToEnd() throws Exception {
        String letan = bearer("letan");
        String doctorLogin = jdbc.queryForObject("SELECT COALESCE(username, email) FROM users WHERE id = ?", String.class, doctorAUserId);
        Long patientUserId = jdbc.queryForObject("""
                SELECT u.id FROM users u JOIN roles r ON r.id = u.role_id
                WHERE r.code = 'PATIENT' AND u.enabled = TRUE ORDER BY u.id LIMIT 1""", Long.class);

        List<Long> createdApptIds = new ArrayList<>();
        List<Long> createdPatientIds = new ArrayList<>();
        try {
            for (int i = 1; i <= 4; i++) {
                String p = "094900010" + i;
                var w = send(post("/api/reception/walk-in"), letan, Map.of(
                        "workShiftId", allDayShiftId,
                        "doctorUserId", doctorAUserId,
                        "phone", p,
                        "newPatient", Map.of("fullName", "QA Reorder " + i, "phone", p, "gender", "Nam")
                ));
                assertThat(w.getStatus()).as(body(w)).isEqualTo(201);
                JsonNode wn = json.readTree(body(w));
                createdApptIds.add(wn.get("id").asLong());
                createdPatientIds.add(wn.get("patientId").asLong());
            }
            long id1 = createdApptIds.get(0);
            long id2 = createdApptIds.get(1);
            long id3 = createdApptIds.get(2);
            long id4 = createdApptIds.get(3);

            jdbc.update("UPDATE appointment SET booked_by_user_id = ? WHERE id = ?", patientUserId, id4);
            jdbc.update("UPDATE appointment SET status = 'IN_PROGRESS', call_count = 1 WHERE id = ?", id1);
            jdbc.update("UPDATE appointment SET call_count = 2 WHERE id = ?", id2);

            short q1 = jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id1);
            short q2 = jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id2);
            short q3 = jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id3);
            short q4 = jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id4);

            // Kiểm tra /api/reception/queue trả về callCount và noShowCount chính xác
            var qRes = send(get("/api/reception/queue").param("workShiftId", String.valueOf(allDayShiftId)), letan, null);
            assertThat(qRes.getStatus()).as(body(qRes)).isEqualTo(200);
            assertThat(body(qRes)).contains("\"callCount\":2").contains("\"noShowCount\":0");

            // 1. Khóa cứng IN_PROGRESS
            var lock1 = send(post("/api/reception/appointments/" + id1 + "/reorder-queue"), letan, Map.of("action", "DOWN"));
            assertThat(lock1.getStatus()).isEqualTo(409);
            assertThat(json.readTree(body(lock1)).get("code").asText()).isEqualTo("CANNOT_REORDER_QUEUE");

            var lockTarget = send(post("/api/reception/appointments/" + id4 + "/reorder-queue"), letan,
                    Map.of("action", "SET", "targetQueueNumber", q1));
            assertThat(lockTarget.getStatus()).isEqualTo(400);
            assertThat(json.readTree(body(lockTarget)).get("code").asText()).isEqualTo("QUEUE_TARGET_INVALID");

            // 2. id2 đang được bác sĩ gọi loa (call_count = 2): chèn đè lên q2 làm id2 bị lùi sẽ bị chặn 409 PATIENT_BEING_CALLED
            var blockedByCalling = send(post("/api/reception/appointments/" + id4 + "/reorder-queue"), letan,
                    Map.of("action", "SET", "targetQueueNumber", q2));
            assertThat(blockedByCalling.getStatus()).isEqualTo(409);
            assertThat(json.readTree(body(blockedByCalling)).get("code").asText()).isEqualTo("PATIENT_BEING_CALLED");

            // Chèn id4 vào q3 (ngay sau ca đang gọi loa id2): id2 giữ nguyên q2, id4=q3, id3=q4 → hợp lệ 200 OK
            var moveAfterCalling = send(post("/api/reception/appointments/" + id4 + "/reorder-queue"), letan,
                    Map.of("action", "SET", "targetQueueNumber", q3));
            assertThat(moveAfterCalling.getStatus()).as(body(moveAfterCalling)).isEqualTo(200);
            assertThat(json.readTree(body(moveAfterCalling)).get("queueNumber").asInt()).isEqualTo(q3);
            assertThat(jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id1)).isEqualTo(q1);
            assertThat(jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id2)).isEqualTo(q2);
            assertThat(jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id4)).isEqualTo(q3);
            assertThat(jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id3)).isEqualTo(q4);

            // 3. Thông báo QUEUE_REORDERED cho bệnh nhân và bác sĩ
            long patNotif = jdbc.queryForObject(
                    "SELECT count(*) FROM notification WHERE user_id = ? AND type = 'QUEUE_REORDERED' AND ref_id = ?",
                    Long.class, patientUserId, id4);
            long docNotif = jdbc.queryForObject(
                    "SELECT count(*) FROM notification WHERE user_id = ? AND type = 'QUEUE_REORDERED' AND ref_id = ?",
                    Long.class, doctorAUserId, id4);
            assertThat(patNotif).isEqualTo(1L);
            assertThat(docNotif).isEqualTo(1L);

            // 4. Đẩy xuống 1 bậc (DOWN) từ id4 (q3 → q4, id3 q4 → q3)
            var down = send(post("/api/reception/appointments/" + id4 + "/reorder-queue"), letan, Map.of("action", "DOWN"));
            assertThat(down.getStatus()).as(body(down)).isEqualTo(200);
            assertThat(jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id4)).isEqualTo(q4);
            assertThat(jdbc.queryForObject("SELECT queue_number FROM appointment WHERE id = ?", Short.class, id3)).isEqualTo(q3);

            // 5. Bác sĩ đọc thông báo qua /api/notifications nhưng bị 403 khi gọi reorder-queue
            if (doctorLogin != null) {
                var docLoginRes = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsString(Map.of("login", doctorLogin, "password", DEMO_PASSWORD))))
                        .andReturn().getResponse();
                if (docLoginRes.getStatus() == 200) {
                    String docBearer = "Bearer " + json.readTree(body(docLoginRes)).get("accessToken").asText();
                    var forbidden = send(post("/api/reception/appointments/" + id4 + "/reorder-queue"),
                            docBearer, Map.of("action", "UP"));
                    assertThat(forbidden.getStatus()).isEqualTo(403);

                    var docInbox = send(get("/api/notifications"), docBearer, null);
                    assertThat(docInbox.getStatus()).as(body(docInbox)).isEqualTo(200);
                    assertThat(body(docInbox)).contains("QUEUE_REORDERED");
                }
            }
        } finally {
            for (Long aid : createdApptIds) {
                jdbc.update("DELETE FROM notification WHERE ref_id = ? AND type = 'QUEUE_REORDERED'", aid);
                jdbc.update("DELETE FROM appointment WHERE id = ?", aid);
            }
            for (Long pid : createdPatientIds) {
                jdbc.update("DELETE FROM patient WHERE id = ?", pid);
            }
        }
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
