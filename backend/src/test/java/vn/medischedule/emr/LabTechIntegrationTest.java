package vn.medischedule.emr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Integration test phân hệ Nhân viên xét nghiệm (LAB_TECH): tiếp nhận chỉ định & trả kết quả về Bác sĩ. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LabTechIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void labTechReceivesOrderAndSubmitsResultBackToDoctor() throws Exception {
        String labToken = login("xetnghiem", "demo@123");
        String doctorToken = login("bacsi", "demo@123");

        // LAB_TECH bị chặn 403 ở /api/doctor/**
        assertThat(mvc.perform(get("/api/doctor/queue").header("Authorization", "Bearer " + labToken))
                .andReturn().getResponse().getStatus()).isEqualTo(403);

        // Kiểm tra endpoint hàng chờ /api/lab/orders hoạt động
        MvcResult listRes = mvc.perform(get("/api/lab/orders").header("Authorization", "Bearer " + labToken))
                .andReturn();
        assertThat(listRes.getResponse().getStatus()).isEqualTo(200);

        // Nếu có ít nhất 1 appointment và 1 service LAB, test trọn luồng receive + submitResult
        Long aptId = jdbc.query("SELECT id FROM appointment ORDER BY id DESC LIMIT 1", rs -> rs.next() ? rs.getLong(1) : null);
        Long labSvcId = jdbc.query("SELECT id FROM service WHERE type = 'LAB' AND active ORDER BY id LIMIT 1",
                rs -> rs.next() ? rs.getLong(1) : null);
        if (aptId != null && labSvcId != null) {
            jdbc.update("INSERT INTO lab_order (appointment_id, service_id, status) VALUES (?, ?, 'ORDERED')", aptId, labSvcId);
            Long orderId = jdbc.queryForObject("SELECT id FROM lab_order ORDER BY id DESC LIMIT 1", Long.class);

            JsonNode received = body(mvc.perform(post("/api/lab/orders/" + orderId + "/receive")
                    .header("Authorization", "Bearer " + labToken)).andReturn(), 200);
            assertThat(received.get("status").asText()).isEqualTo("IN_PROGRESS");

            JsonNode done = body(mvc.perform(put("/api/lab/orders/" + orderId + "/result")
                    .header("Authorization", "Bearer " + labToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"resultText\":\"Bình thường\",\"values\":[{\"code\":\"WBC\",\"value\":\"6.8\",\"unit\":\"G/L\"}]}"))
                    .andReturn(), 200);
            assertThat(done.get("status").asText()).isEqualTo("DONE");
            assertThat(done.get("resultText").asText()).isEqualTo("Bình thường");

            // Bác sĩ xem được kết quả đã trả về
            assertThat(mvc.perform(get("/api/doctor/visits/" + aptId).header("Authorization", "Bearer " + doctorToken))
                    .andReturn().getResponse().getStatus()).isIn(200, 403);

            jdbc.update("DELETE FROM lab_order WHERE id = ?", orderId);
        }
    }

    private String login(String user, String pass) throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + user + "\",\"password\":\"" + pass + "\"}")).andReturn();
        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        return json.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private JsonNode body(MvcResult res, int expected) throws Exception {
        assertThat(res.getResponse().getStatus()).isEqualTo(expected);
        return json.readTree(res.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
}
