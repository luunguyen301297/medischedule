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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Integration test Khu Bác sĩ — Lô 3 (D6 Giám sát mạn tính & D7 Thu nhập, hoa hồng) trên DB qa_* + Flyway V42.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DoctorChronicAndIncomeIntegrationTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    private String doctorToken;
    private Long doctorStaffId;
    private Long patientId;
    private Long createdPlanId;
    private final LocalDate today = LocalDate.now(CLINIC_ZONE);
    private final String run = String.valueOf(System.nanoTime() % 1_000_000L);

    @BeforeEach
    void setUp() throws Exception {
        doctorToken = body(mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"bacsi\",\"password\":\"demo@123\"}")).andReturn(), 200)
                .get("accessToken").asText();
        doctorStaffId = jdbc.queryForObject(
                "SELECT s.id FROM staff s JOIN users u ON u.id = s.user_id WHERE u.username = 'bacsi'",
                Long.class);
        jdbc.update("""
                INSERT INTO patient (patient_code, full_name, phone, source)
                VALUES (?, ?, ?, 'RECEPTION')
                """, "BN-L3-" + run, "Bệnh nhân Mạn tính " + run, "0977" + run);
        patientId = jdbc.queryForObject("SELECT id FROM patient WHERE patient_code = ?", Long.class, "BN-L3-" + run);
    }

    @AfterEach
    void cleanUp() {
        if (createdPlanId != null) {
            jdbc.update("DELETE FROM health_measurement WHERE care_plan_id = ?", createdPlanId);
            jdbc.update("DELETE FROM care_plan WHERE id = ?", createdPlanId);
        }
        if (patientId != null) {
            jdbc.update("DELETE FROM patient WHERE id = ?", patientId);
        }
        if (doctorStaffId != null) {
            jdbc.update("DELETE FROM doctor_commission WHERE doctor_id = ? AND month = ?",
                    doctorStaffId, YearMonth.now(CLINIC_ZONE).atDay(1));
        }
    }

    @Test
    void chronicMonitoringChartAlertsAndUpdatePlanFlow() throws Exception {
        // 1. Tạo CarePlan cho bệnh nhân thuộc bác sĩ hiện tại
        jdbc.update("""
                INSERT INTO care_plan (patient_id, doctor_id, icd10_code, thresholds, reminder_times, status)
                VALUES (?, ?, 'I10', '[{"metric":"BP_SYS","warn":140,"critical":160}]'::jsonb, '["08:00","20:00"]'::jsonb, 'ACTIVE')
                """, patientId, doctorStaffId);
        createdPlanId = jdbc.queryForObject(
                "SELECT id FROM care_plan WHERE patient_id = ? AND doctor_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, patientId, doctorStaffId);

        // 2. Ghi nhận chỉ số vượt ngưỡng CRITICAL (175 >= 160) -> tự đánh dấu alertLevel = CRITICAL (AC-02)
        JsonNode m = body(mvc.perform(auth(post("/api/doctor/chronic/plans/" + createdPlanId + "/measurements"), doctorToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"metric\":\"BP_SYS\",\"value\":175.0}")).andReturn(), 201);
        long measId = m.get("id").asLong();
        assertThat(m.get("alertLevel").asText()).isEqualTo("CRITICAL");

        // 3. Danh sách kế hoạch hiển thị unhandledAlertCount = 1 (AC-01)
        JsonNode plans = body(mvc.perform(auth(get("/api/doctor/chronic/plans?status=ACTIVE"), doctorToken)).andReturn(), 200);
        assertThat(plans.toString()).contains("\"unhandledAlertCount\":1");

        // 4. Xử lý cảnh báo vượt ngưỡng (AC-03)
        JsonNode handled = body(mvc.perform(auth(post("/api/doctor/chronic/measurements/" + measId + "/handle"), doctorToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"alertAction\":\"CONTACTED\",\"alertNote\":\"Đã gọi hướng dẫn uống thuốc hạ áp\"}")).andReturn(), 200);
        assertThat(handled.get("alertAction").asText()).isEqualTo("CONTACTED");
        assertThat(handled.get("alertHandledAt").asText()).isNotBlank();

        // 5. Điều chỉnh ngưỡng kế hoạch (AC-04)
        JsonNode updated = body(mvc.perform(auth(put("/api/doctor/chronic/plans/" + createdPlanId), doctorToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "status", "ACTIVE",
                        "thresholds", List.of(Map.of("metric", "BP_SYS", "warn", 135, "critical", 155)),
                        "reminderTimes", List.of("07:30"))))).andReturn(), 200);
        assertThat(updated.get("thresholds").get(0).get("warn").asInt()).isEqualTo(135);
    }

    @Test
    void doctorIncomeAndDisputeFlow() throws Exception {
        String month = YearMonth.from(today).toString();

        // 1. Xem thu nhập tháng hiện tại của chính mình (AC-05, AC-06)
        JsonNode income = body(mvc.perform(auth(get("/api/doctor/income?month=" + month), doctorToken)).andReturn(), 200);
        assertThat(income.get("month").asText()).isEqualTo(month);
        assertThat(income.get("policy").get("perVisitAmount").decimalValue()).isGreaterThan(BigDecimal.ZERO);

        // 2. Gửi yêu cầu đối soát -> disputeStatus = OPEN; gửi lần 2 bị chặn 409 (AC-07)
        JsonNode disputed = body(mvc.perform(auth(post("/api/doctor/income/dispute"), doctorToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("month", month, "note", "Kiểm tra lại số lượt chỉ định")))).andReturn(), 200);
        assertThat(disputed.get("disputeStatus").asText()).isEqualTo("OPEN");

        assertThat(mvc.perform(auth(post("/api/doctor/income/dispute"), doctorToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("month", month, "note", "Gửi trùng"))))
                .andReturn().getResponse().getStatus()).isEqualTo(409);
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req, String token) {
        return req.header("Authorization", "Bearer " + token);
    }

    private JsonNode body(MvcResult res, int expectedStatus) throws Exception {
        assertThat(res.getResponse().getStatus()).isEqualTo(expectedStatus);
        return json.readTree(res.getResponse().getContentAsString());
    }
}
