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

    @Autowired
    private vn.medischedule.pharmacy.service.MedicationReminderService reminders;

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

    /** Đơn mẫu V52: giờ gợi ý theo giờ ăn; đổi giờ ăn không đổi giờ nhắc đã bật (AC-22..24). */
    @Test
    void suggestedTimesFollowMealTimes() throws Exception {
        String me = bearer("0396777333", "12345678");
        String url = "/api/patient/medication-reminders";
        jdbc.update("DELETE FROM patient_meal_time WHERE user_id = (SELECT id FROM users WHERE phone = '0396777333')");
        assertThat(body(send(get(url + "/meal-times"), me, null))).contains("07:00", "12:00", "19:00", "22:00");
        JsonNode ome = omeprazole(url, me);
        assertThat(ome.get("intakeText").asText()).isEqualTo("Sáng, tối · trước ăn 30 phút");
        assertThat(ome.get("suggestedTimes").findValuesAsText("time")).containsExactly("06:30", "18:30");
        assertThat(ome.get("suggestedTimes").get(0).get("label").asText()).isEqualTo("trước bữa sáng 30 phút");

        assertThat(send(put(url + "/" + ome.get("prescriptionItemId").asLong()), me,
                Map.of("reminderTimes", java.util.List.of("06:30", "18:30"))).getStatus()).isEqualTo(200);
        assertThat(send(put(url + "/meal-times"), me, Map.of("breakfast", "12:30", "lunch", "12:00", "dinner", "19:00",
                "bedtime", "22:00")).getStatus()).isEqualTo(400);
        assertThat(send(put(url + "/meal-times"), me, Map.of("breakfast", "06:15", "lunch", "12:00", "dinner", "19:00",
                "bedtime", "22:00")).getStatus()).isEqualTo(200);
        ome = omeprazole(url, me);
        assertThat(ome.get("suggestedTimes").findValuesAsText("time")).containsExactly("05:45", "18:30");
        assertThat(ome.get("reminderTimes").toString()).isEqualTo("[\"06:30\",\"18:30\"]");
    }

    /** Tới giờ nhắc: thông báo nêu tên thuốc và cách uống, nhắc lại một lần rồi ghi đã uống (AC-25, AC-26). */
    @Test
    void dueReminderIsSentWithDrugNameThenSnoozedAndTaken() throws Exception {
        String me = bearer("0396777333", "12345678");
        String url = "/api/patient/medication-reminders";
        JsonNode ome = omeprazole(url, me);
        // Hai phút liền nhau: test không trượt khi chạy qua ranh giới phút
        java.time.LocalTime now = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).withSecond(0).withNano(0);
        var res = send(put(url + "/" + ome.get("prescriptionItemId").asLong()), me, Map.of("reminderTimes",
                java.util.List.of(now.toString(), now.plusMinutes(1).toString())));
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);

        reminders.sendDueReminders();
        JsonNode sent = latestNotice(me);
        assertThat(sent.get("content").asText()).contains("Omeprazol 20mg").containsPattern("trước (ăn|bữa)");

        String action = "/api/patient/notifications/" + sent.get("id").asLong() + "/medication-action";
        assertThat(send(post(action), me, Map.of("action", "SNOOZE", "snoozeMinutes", 15)).getStatus()).isEqualTo(200);
        jdbc.update("UPDATE medication_reminder_occurrence SET snoozed_until = now() - interval '1 minute' WHERE state = 'SNOOZED'");
        reminders.sendDueSnoozes();
        JsonNode again = latestNotice(me);
        assertThat(again.get("content").asText()).startsWith("Nhắc lại: ").contains("Omeprazol 20mg");
        assertThat(send(post("/api/patient/notifications/" + again.get("id").asLong() + "/medication-action"), me,
                Map.of("action", "TAKEN")).getStatus()).isEqualTo(200);
        send(put(url + "/" + ome.get("prescriptionItemId").asLong()), me, Map.of("reminderTimes", java.util.List.of()));
    }

    private JsonNode latestNotice(String me) throws Exception {
        JsonNode page = json.readTree(body(send(get("/api/patient/notifications?page=0&size=20"), me, null)));
        for (JsonNode n : page.get("content")) {
            if (n.get("type").asText().equals("MEDICATION_REMINDER")) return n;
        }
        throw new AssertionError("Không có thông báo nhắc thuốc: " + page);
    }

    private JsonNode omeprazole(String url, String me) throws Exception {
        for (JsonNode n : json.readTree(body(send(get(url), me, null)))) {
            if (n.get("drugName").asText().equals("Omeprazol 20mg") && !n.get("intakeText").isNull()) return n;
        }
        throw new AssertionError("Thiếu đơn mẫu V52");
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private String bearer(String username) throws Exception {
        return bearer(username, "demo@123");
    }

    private String bearer(String username, String password) throws Exception {
        MockHttpServletResponse response = send(post("/api/auth/login"), null,
                Map.of("login", username, "password", password));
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
