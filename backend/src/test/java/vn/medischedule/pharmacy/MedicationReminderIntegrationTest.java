package vn.medischedule.pharmacy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.QaIntegrationTest;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Patient medication reminder route, authorization and V49 schema checks; runs only on qa_* through QaIntegrationTest. */
@SpringBootTest
@AutoConfigureMockMvc
class MedicationReminderIntegrationTest extends QaIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void v49CreatesReminderTablesAndDedupeIndex() {
        assertThat(count("SELECT count(*) FROM information_schema.tables WHERE table_name IN "
                + "('medication_reminder', 'medication_reminder_occurrence', 'medication_reminder_attempt')"))
                .isEqualTo(3);
        assertThat(count("SELECT count(*) FROM pg_indexes WHERE indexname IN "
                + "('uq_notification_dedupe_key', 'uq_medication_reminder_occurrence', "
                + "'uq_medication_reminder_attempt')"))
                .isEqualTo(3);
        assertThat(count("SELECT count(*) FROM information_schema.columns WHERE table_name = 'notification' "
                + "AND column_name = 'dedupe_key'"))
                .isEqualTo(1);
    }

    @Test
    void reminderEndpointsRequirePatientRoleAndHideUnknownResources() throws Exception {
        assertThat(send(get("/api/patient/medication-reminders"), null, null).getStatus()).isEqualTo(401);
        assertThat(send(get("/api/patient/medication-reminders"), bearer("letan"), null).getStatus()).isEqualTo(403);
        assertThat(send(put("/api/patient/medication-reminders/999999999"), bearer("benhnhan"),
                Map.of("reminderTimes", java.util.List.of("08:00"))).getStatus()).isEqualTo(404);

        MockHttpServletResponse action = send(post("/api/patient/notifications/999999999/medication-action"),
                bearer("benhnhan"), Map.of("action", "TAKEN"));
        assertThat(action.getStatus()).isEqualTo(404);
        JsonNode error = json.readTree(body(action));
        assertThat(error.get("code").asText()).isEqualTo("NOTIFICATION_NOT_FOUND");
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private String bearer(String username) throws Exception {
        MockHttpServletResponse response = send(post("/api/auth/login"), null,
                Map.of("username", username, "password", "demo@123"));
        assertThat(response.getStatus()).as(body(response)).isEqualTo(200);
        return "Bearer " + json.readTree(body(response)).get("accessToken").asText();
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, String auth, Object payload)
            throws Exception {
        if (auth != null) request.header("Authorization", auth);
        if (payload != null) request.contentType("application/json").content(json.writeValueAsBytes(payload));
        return mvc.perform(request).andReturn().getResponse();
    }

    private static String body(MockHttpServletResponse response) throws Exception {
        return response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }
}
