package vn.medischedule.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.medischedule.QaIntegrationTest;
import vn.medischedule.ai.service.AiChatService;
import vn.medischedule.booking.service.BookingRateLimiter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Trợ lý AI qua HTTP trên DB qa_* (ai-doctor-booking AC-16..35): Ollama thay bằng server giả trong JVM, ghi lại request
 * (để kiểm dữ liệu đưa vào prompt) và trả câu trả lời định sẵn. Hành vi thật của model kiểm ở bước Chạy thật.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AiChatIntegrationTest extends QaIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String DEMO_PASSWORD = "demo@123";
    private static final String GUEST_PHONE = "0977000872";
    private static final String ACCOUNT_PHONE = "0977000870";
    private static final String RELATIVE_PHONE = "0977000871";
    private static final String ROOM = "QA-AI-01";
    private static final AtomicInteger IP_SEQ = new AtomicInteger(1);
    private static final DateTimeFormatter VN_DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final List<JsonNode> REQUESTS = new CopyOnWriteArrayList<>();
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static volatile String modelReply = "";
    private static volatile int modelStatus = 200;
    private static final HttpServer OLLAMA = fakeOllama();

    @DynamicPropertySource
    static void fakeAi(DynamicPropertyRegistry registry) {
        registry.add("app.ai.base-url", () -> "http://127.0.0.1:" + OLLAMA.getAddress().getPort() + "/v1");
    }

    private static HttpServer fakeOllama() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/chat/completions", exchange -> {
                JsonNode req = MAPPER.readTree(exchange.getRequestBody().readAllBytes());
                REQUESTS.add(req);
                String out;
                if (modelStatus != 200) {
                    out = "{\"error\":\"boom\"}";
                } else if (req.path("stream").asBoolean()) {
                    StringBuilder sse = new StringBuilder();
                    String text = modelReply;
                    for (int i = 0; i < text.length(); i += 7) {
                        sse.append("data: ").append(MAPPER.writeValueAsString(Map.of("choices",
                                        List.of(Map.of("delta", Map.of("content", text.substring(i, Math.min(i + 7, text.length())))))))
                        ).append("\n\n");
                    }
                    out = sse.append("data: [DONE]\n\n").toString();
                } else {
                    out = MAPPER.writeValueAsString(Map.of("choices",
                            List.of(Map.of("message", Map.of("content", modelReply)))));
                }
                byte[] bytes = out.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type",
                        req.path("stream").asBoolean() ? "text/event-stream" : "application/json");
                exchange.sendResponseHeaders(modelStatus, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookingRateLimiter limiter;
    @Autowired AiChatService ai;

    long doctorUserId;
    long staffId;
    long specialtyId;
    long workShiftId;
    long patientUserId;
    String specialtyName;
    String doctorName;
    String shiftName;
    String originalPatientPhone;
    String ip;
    final LocalDate today = LocalDate.now(ZONE);
    final LocalDate tomorrow = today.plusDays(1);

    @BeforeEach
    void setUp() {
        ((Map<?, ?>) ReflectionTestUtils.getField(limiter, "hits")).clear();
        ip = "10.88.0." + IP_SEQ.getAndIncrement();
        modelStatus = 200;
        modelReply = "Xin chào.\n[[KHOA: KHONG; CAP_CUU: KHONG]]";

        doctorUserId = id("SELECT id FROM users WHERE username = 'bacsi'");
        patientUserId = id("SELECT id FROM users WHERE username = 'benhnhan'");
        specialtyId = id("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 1");
        jdbc.update("UPDATE users SET enabled = TRUE WHERE id = ?", doctorUserId);
        jdbc.update("INSERT INTO room (name, specialty_id) VALUES (?, ?) ON CONFLICT DO NOTHING", ROOM, specialtyId);
        jdbc.update("UPDATE room SET active = TRUE, specialty_id = ? WHERE name = ?", specialtyId, ROOM);
        jdbc.update("INSERT INTO staff (user_id, full_name) SELECT id, full_name FROM users WHERE id = ? "
                + "ON CONFLICT (user_id) DO NOTHING", doctorUserId);
        jdbc.update("UPDATE staff SET active = TRUE, specialty_id = ?, accepts_designation = TRUE WHERE user_id = ?",
                specialtyId, doctorUserId);
        jdbc.update("UPDATE specialty SET slot_minutes = 15 WHERE id = ?", specialtyId);
        staffId = id("SELECT id FROM staff WHERE user_id = " + doctorUserId);
        workShiftId = id("SELECT id FROM work_shift WHERE active ORDER BY start_time LIMIT 1");
        specialtyName = text("SELECT name FROM specialty WHERE id = " + specialtyId);
        shiftName = text("SELECT name FROM work_shift WHERE id = " + workShiftId);
        doctorName = text("SELECT full_name FROM users WHERE id = " + doctorUserId);
        originalPatientPhone = text("SELECT phone FROM users WHERE id = " + patientUserId);
        cleanUp();
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", ACCOUNT_PHONE, patientUserId);
        // Xóa phân ca mẫu V43 trong cửa sổ để lịch trực của test là duy nhất
        jdbc.update("DELETE FROM work_assignment WHERE work_date >= ?", today);
    }

    @AfterEach
    void cleanUp() {
        String mine = "SELECT id FROM appointment WHERE doctor_id = " + staffId + " OR booker_phone LIKE '09770008__' "
                + "OR patient_id IN (SELECT id FROM patient WHERE owner_user_id = " + patientUserId + ")";
        jdbc.update("DELETE FROM medical_record WHERE appointment_id IN (" + mine + ")");
        jdbc.update("DELETE FROM appointment WHERE id IN (" + mine + ")");
        jdbc.update("DELETE FROM patient WHERE phone LIKE '09770008__' OR owner_user_id = ?", patientUserId);
        jdbc.update("DELETE FROM shift WHERE doctor_id = ? AND work_date >= ?", staffId, today);
        jdbc.update("DELETE FROM work_assignment WHERE work_date >= ?", today);
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", originalPatientPhone, patientUserId);
        jdbc.update("UPDATE work_shift SET active = TRUE WHERE id = ?", workShiftId);
    }

    // ---------- Lịch trực (AC-16, AC-19) ----------

    @Test
    void adminRosterChangesAreSeenByTheNextQuestion() throws Exception {
        String admin = bearer("admin");
        var assigned = send(post("/api/admin/work-schedule"), admin,
                Map.of("date", tomorrow.toString(), "shiftId", workShiftId, "userIds", List.of(doctorUserId)));
        assertThat(assigned.getStatus()).as(body(assigned)).isEqualTo(201);
        long assignmentId = json.readTree(body(assigned)).get(0).get("id").asLong();

        chat(null, "sáng mai có bác sĩ nào trực không");
        assertThat(scheduleBlock()).contains("Ngày mai — ",
                VN_DAY.format(tomorrow) + ":\n- " + shiftName + ": " + specialtyName + ": " + doctorName,
                VN_DAY.format(today) + ": không có bác sĩ", VN_DAY.format(today.plusDays(2)) + ":")
                .doesNotContain(VN_DAY.format(today.plusDays(3)) + ":");

        // Ca tắt / bác sĩ ngừng hoạt động không được đưa vào
        jdbc.update("UPDATE work_shift SET active = FALSE WHERE id = ?", workShiftId);
        chat(null, "sáng mai ai trực");
        assertThat(scheduleBlock()).doesNotContain(doctorName);
        jdbc.update("UPDATE work_shift SET active = TRUE WHERE id = ?", workShiftId);
        jdbc.update("UPDATE users SET enabled = FALSE WHERE id = ?", doctorUserId);
        chat(null, "sáng mai ai trực");
        assertThat(scheduleBlock()).doesNotContain(doctorName);
        jdbc.update("UPDATE users SET enabled = TRUE WHERE id = ?", doctorUserId);

        assertThat(send(delete("/api/admin/work-schedule/" + assignmentId), admin, null).getStatus()).isEqualTo(204);
        chat(null, "sáng mai ai trực");
        assertThat(scheduleBlock()).doesNotContain(doctorName);
    }

    // ---------- Khách: đề xuất + đặt lịch (AC-20, 23, 29, 30, 35) ----------

    @Test
    void guestGetsDoctorsAndDraftWithoutCreatingAnythingThenBooksWithDraftIds() throws Exception {
        roster(tomorrow);
        long appointments = id("SELECT count(*) FROM appointment");
        long patients = id("SELECT count(*) FROM patient");
        // Model viết thường tên ca, thêm "bác sĩ" và bỏ "BS."
        modelReply = dat(tomorrow, shiftName.toLowerCase(), "bác sĩ " + doctorName.replaceFirst("^BS\\.\\s*", ""),
                "Khách AI", "0977 000 872");

        JsonNode reply = chat(null, "đặt giúp tôi sáng mai");

        // Có thẻ thì chữ trả lời là câu của server, không phải của model (B-13)
        assertThat(reply.get("reply").asText()).startsWith("Lịch bạn chọn:").contains("Lịch chưa được đặt");
        assertThat(reply.get("specialty").asText()).isEqualTo(specialtyName);
        assertThat(reply.get("doctors")).hasSize(1);
        JsonNode d = reply.get("doctors").get(0);
        assertThat(d.get("userId").asLong()).isEqualTo(doctorUserId);
        assertThat(d.get("date").asText()).isEqualTo(tomorrow.toString());
        assertThat(d.get("workShiftId").asLong()).isEqualTo(workShiftId);
        assertThat(d.get("lastVisit").isNull()).isTrue();
        JsonNode b = reply.get("booking");
        assertThat(b.get("date").asText()).isEqualTo(tomorrow.toString());
        assertThat(b.get("doctorUserId").asLong()).isEqualTo(doctorUserId);
        assertThat(b.get("specialtyId").asLong()).isEqualTo(specialtyId);
        assertThat(b.get("fullName").asText()).isEqualTo("Khách AI");
        assertThat(b.get("phone").asText()).isEqualTo(GUEST_PHONE);
        assertThat(id("SELECT count(*) FROM appointment")).isEqualTo(appointments);
        assertThat(id("SELECT count(*) FROM patient")).isEqualTo(patients);

        var booked = send(post("/api/public/bookings"), null, bookingBody(b, "Đau đầu", true));
        assertThat(booked.getStatus()).as(body(booked)).isEqualTo(201);
        Map<String, Object> a = jdbc.queryForMap("SELECT channel, doctor_id, specialty_id, visit_date::text AS d, "
                + "symptoms FROM appointment WHERE booking_code = ?", json.readTree(body(booked)).get("bookingCode").asText());
        assertThat(a.get("channel")).isEqualTo("GUEST");
        assertThat(a.get("doctor_id")).isEqualTo(staffId);
        assertThat(a.get("specialty_id")).isEqualTo(specialtyId);
        assertThat(a.get("d")).isEqualTo(tomorrow.toString());
        assertThat(a.get("symptoms")).isEqualTo("Đau đầu");
    }

    @Test
    void doctorNotAcceptingDesignationGivesDraftBySpecialtyThatBooks() throws Exception {
        roster(tomorrow);
        jdbc.update("UPDATE staff SET accepts_designation = FALSE WHERE id = ?", staffId);
        modelReply = dat(tomorrow, shiftName, doctorName, "Khách AI", GUEST_PHONE);

        JsonNode b = chat(null, "đặt với bác sĩ đó").get("booking");

        assertThat(b.get("doctorUserId").isNull()).isTrue();
        assertThat(b.get("designationFee").isNull()).isTrue();
        assertThat(b.get("note").asText()).contains(doctorName, "không nhận khám chỉ định", "(không tính phí chỉ định)");
        // Model còn hỏi lại thì chưa có thẻ (B-03)
        modelReply = modelReply.replace("kiểm tra thẻ.", "đồng ý không?");
        assertThat(chat(null, "đặt với bác sĩ đó").get("booking").isNull()).isTrue();
        var booked = send(post("/api/public/bookings"), null, bookingBody(b, null, true));
        assertThat(booked.getStatus()).as(body(booked)).isEqualTo(201);
        assertThat(json.readTree(body(booked)).get("doctorName").isNull()).isTrue();
    }

    @Test
    void draftRejectedByBookingKeepsServerMessageAndStaleDoctorGivesNoDraft() throws Exception {
        roster(tomorrow);
        modelReply = dat(tomorrow, shiftName, doctorName, "Khách AI", GUEST_PHONE);
        JsonNode b = chat(null, "đặt lịch").get("booking");

        Map<String, Object> badPhone = bookingBody(b, null, true);
        badPhone.put("phone", "123");
        var res = send(post("/api/public/bookings"), null, badPhone);
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(body(res)).contains("Số điện thoại gồm 10 số");

        // Admin gỡ phân ca sau khi thẻ đã hiện
        jdbc.update("DELETE FROM work_assignment WHERE work_date = ?", tomorrow);
        var gone = send(post("/api/public/bookings"), null, bookingBody(b, null, true));
        assertThat(gone.getStatus()).as(body(gone)).isBetween(400, 409);
        assertThat(body(gone)).contains("\"code\"", "\"message\"");
        JsonNode next = chat(null, "vậy đặt lại giúp tôi");
        assertThat(next.get("booking").isNull()).isTrue();
        assertThat(next.get("doctors")).isEmpty();
    }

    // ---------- Bệnh nhân (AC-24, 25, 26, 30) ----------

    @Test
    void patientSeesPastDoctorFromOwnDoneVisitOnlyAndBooksForSelf() throws Exception {
        roster(tomorrow);
        String patient = bearer("benhnhan");
        var mine = send(post("/api/bookings"), patient, patientBody(null));
        assertThat(mine.getStatus()).as(body(mine)).isEqualTo(201);
        String code = json.readTree(body(mine)).get("bookingCode").asText();
        var relative = send(post("/api/bookings"), patient,
                patientBody(Map.of("fullName", "NGUOITHAN QA", "phone", RELATIVE_PHONE)));
        assertThat(relative.getStatus()).as(body(relative)).isEqualTo(201);

        // Lịch còn chờ khám: chưa phải "đã khám"
        modelReply = "Nên khám.\n[[KHOA: " + specialtyName + "; CAP_CUU: KHONG]]";
        assertThat(chat(patient, "tôi bị đau đầu").get("doctors").get(0).get("lastVisit").isNull()).isTrue();
        assertThat(scheduleBlock()).contains("không hỏi họ tên").doesNotContain("Bác sĩ đã khám cho khách");

        // Cả lịch của mình và của người thân chuyển Đã khám, ngày người thân mới hơn
        LocalDate visited = today.minusDays(20);
        jdbc.update("UPDATE appointment SET status = 'DONE', visit_date = ?, finished_at = now() "
                + "WHERE booking_code = ?", visited, code);
        jdbc.update("UPDATE appointment SET status = 'DONE', visit_date = ?, finished_at = now() "
                + "WHERE booking_code = ?", today.minusDays(5),
                json.readTree(body(relative)).get("bookingCode").asText());
        jdbc.update("INSERT INTO medical_record (appointment_id, symptoms, diagnosis, signed_at) SELECT id, 'x', "
                + "'CHANDOAN-BIMAT', now() FROM appointment WHERE booking_code = ?", code);

        JsonNode withoutConsent = chat(patient, "tôi bị đau đầu", false);
        assertThat(withoutConsent.get("doctors").get(0).get("lastVisit").isNull()).isTrue();
        assertThat(lastRequest().toString()).doesNotContain("CHANDOAN-BIMAT", "NGUOITHAN QA", RELATIVE_PHONE);
        assertThat(scheduleBlock()).contains("chưa đồng ý dùng hồ sơ").doesNotContain("Bác sĩ đã khám cho khách");

        JsonNode reply = chat(patient, "tôi bị đau đầu", true);
        assertThat(reply.get("doctors").get(0).get("lastVisit").asText()).isEqualTo(visited.toString());
        String prompt = lastRequest().toString();
        assertThat(scheduleBlock()).contains("Bác sĩ đã khám cho khách: " + doctorName,
                visited.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .doesNotContain(today.minusDays(5).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        assertThat(prompt).contains("CHANDOAN-BIMAT")
            .doesNotContain("NGUOITHAN QA", RELATIVE_PHONE, ACCOUNT_PHONE);

        // Khách vãng lai, vai trò khác, token hỏng: không có lịch sử khám
        for (String auth : new String[]{null, bearer("bacsi"), bearer("admin"), "Bearer khong-phai-token"}) {
            JsonNode other = chat(auth, "tôi bị đau đầu", true);
            assertThat(other.get("doctors").get(0).get("lastVisit").isNull()).as(String.valueOf(auth)).isTrue();
            assertThat(scheduleBlock()).as(String.valueOf(auth)).doesNotContain("Bác sĩ đã khám cho khách");
        }

        // AC-30: xác nhận từ thẻ → lịch của hồ sơ tài khoản, họ tên + SĐT theo tài khoản
        modelReply = dat(tomorrow, shiftName, "KHONG", "Tên Model Bịa", "0900000000");
        JsonNode b = chat(patient, "đặt lịch sáng mai").get("booking");
        assertThat(b.get("fullName").isNull()).isTrue();
        assertThat(b.get("phone").isNull()).isTrue();
        jdbc.update("UPDATE appointment SET status = 'CANCELLED' WHERE booker_phone IN (?, ?) AND status = 'BOOKED'",
                ACCOUNT_PHONE, RELATIVE_PHONE);
        var booked = send(post("/api/bookings"), patient, bookingBody(b, "Đau đầu", false));
        assertThat(booked.getStatus()).as(body(booked)).isEqualTo(201);
        assertThat(json.readTree(body(booked)).get("phone").asText()).isEqualTo(ACCOUNT_PHONE);
        assertThat(jdbc.queryForObject("SELECT p.owner_user_id FROM appointment a JOIN patient p ON p.id = a.patient_id "
                        + "WHERE a.booking_code = ?", Long.class,
                json.readTree(body(booked)).get("bookingCode").asText())).isEqualTo(patientUserId);

        // AC-25: bác sĩ từng khám không còn ca trong 7 ngày
        jdbc.update("DELETE FROM work_assignment WHERE work_date >= ?", today);
        modelReply = "Nên khám.\n[[KHOA: " + specialtyName + "; CAP_CUU: KHONG]]";
        assertThat(chat(patient, "tôi bị đau đầu", true).get("doctors")).isEmpty();
        assertThat(scheduleBlock()).contains(doctorName, "hiện chưa có lịch trực 7 ngày tới");
    }

    // ---------- Stream ----------

    @Test
    void streamWithPatientTokenHidesTagAndReturnsDoctorsAndDraft() throws Exception {
        roster(tomorrow);
        modelReply = dat(tomorrow, shiftName, doctorName, "-", "-");
        var result = mvc.perform(withIp(post("/api/public/ai/chat/stream").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer("benhnhan"))
                .content(json.writeValueAsString(Map.of("messages",
                        List.of(Map.of("role", "user", "content", "đặt lịch sáng mai"))))))).andReturn();
        MockHttpServletResponse response = result.getResponse();
        await().atMost(Duration.ofSeconds(20)).until(() -> body(response).contains("event:done"));
        String sse = body(response);

        StringBuilder shown = new StringBuilder();
        JsonNode done = null;
        String event = "";
        for (String line : sse.split("\n")) {
            if (line.startsWith("event:")) event = line.substring(6).strip();
            else if (line.startsWith("data:") && event.equals("delta")) {
                shown.append(json.readTree(line.substring(5)).get("text").asText());
            } else if (line.startsWith("data:") && event.equals("done")) done = json.readTree(line.substring(5));
        }
        assertThat(shown.toString()).startsWith("Mời bạn kiểm tra thẻ.").doesNotContain("[", "DAT", "|");
        assertThat(done.get("doctors").get(0).get("userId").asLong()).isEqualTo(doctorUserId);
        assertThat(done.get("booking").get("doctorUserId").asLong()).isEqualTo(doctorUserId);
        assertThat(lastRequest().path("messages").path(0).path("content").asText()).contains("không hỏi họ tên");
    }

    // ---------- Hồi quy AC-06, 07, 12..15 ----------

    @Test
    void validationRateLimitImageAndModelErrorsStayTheSame() throws Exception {
        var tooLong = send(post("/api/public/ai/chat"), null, ask("a".repeat(1001)));
        assertThat(tooLong.getStatus()).isEqualTo(400);
        var badImage = new LinkedHashMap<>(ask("xem ảnh"));
        badImage.put("image", Base64.getEncoder().encodeToString("%PDF-1.7 xxxxxxxx".getBytes(StandardCharsets.UTF_8)));
        var bad = send(post("/api/public/ai/chat/stream"), bearer("benhnhan"), badImage);
        assertThat(bad.getStatus()).isEqualTo(400);
        assertThat(body(bad)).contains("INVALID_IMAGE");

        var withImage = new LinkedHashMap<>(ask("da tôi bị gì"));
        withImage.put("image", Base64.getEncoder().encodeToString(
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0}));
        assertThat(send(post("/api/public/ai/chat"), null, withImage).getStatus()).isEqualTo(200);
        assertThat(lastRequest().toString()).contains("image_url", "data:image/png;base64,", "Nhiệm vụ 3 ");

        modelStatus = 500;
        var down = send(post("/api/public/ai/chat"), null, ask("xin chào"));
        assertThat(down.getStatus()).isEqualTo(503);
        assertThat(body(down)).contains("AI_UNAVAILABLE");
        modelStatus = 200;

        ip = "10.88.9.9";
        for (int i = 0; i < 20; i++) {
            assertThat(send(post("/api/public/ai/chat"), null, ask("xin chào")).getStatus()).isEqualTo(200);
        }
        assertThat(send(post("/api/public/ai/chat"), null, ask("xin chào")).getStatus()).isEqualTo(429);
    }

    // ---------- V43 ----------

    @Test
    void v43SeedIsIdempotentAndNeverDoubleBooksADoctor() throws Exception {
        assertThat(id("SELECT count(*) FROM flyway_schema_history WHERE version = '43' AND success")).isEqualTo(1);
        String sql = new ClassPathResource("db/migration/V44__seed_doctor_work_assignments.sql")
                .getContentAsString(StandardCharsets.UTF_8);

        int first = jdbc.update(sql);
        assertThat(first).isPositive();
        assertThat(jdbc.update(sql)).isZero();

        assertThat(id("SELECT count(*) FROM work_assignment a JOIN work_assignment b ON a.user_id = b.user_id "
                + "AND a.work_date = b.work_date AND a.id < b.id JOIN work_shift x ON x.id = a.work_shift_id "
                + "JOIN work_shift y ON y.id = b.work_shift_id WHERE a.work_date >= CURRENT_DATE "
                + "AND x.start_time < y.end_time AND y.start_time < x.end_time")).isZero();
        assertThat(id("SELECT count(*) FROM work_assignment a JOIN users u ON u.id = a.user_id "
                + "JOIN roles r ON r.id = u.role_id WHERE a.work_date >= CURRENT_DATE AND r.code <> 'DOCTOR'")).isZero();
        assertThat(id("SELECT count(*) FROM work_assignment WHERE work_date > (now() AT TIME ZONE "
                + "'Asia/Ho_Chi_Minh')::date + 13")).isZero();
    }

    // ---------- helpers ----------

    private void roster(LocalDate date) {
        jdbc.update("INSERT INTO work_assignment (work_date, work_shift_id, user_id) VALUES (?, ?, ?)",
                date, workShiftId, doctorUserId);
    }

    private String dat(LocalDate date, String shift, String doctor, String name, String phone) {
        return "Mời bạn kiểm tra thẻ.\n[[KHOA: %s; CAP_CUU: KHONG; DAT: %s|%s|%s|%s|%s]]"
                .formatted(specialtyName, VN_DAY.format(date), shift, doctor, name, phone);
    }

    /** Body đặt lịch đúng như web ghép từ BookingDraft. */
    private Map<String, Object> bookingBody(JsonNode draft, String symptoms, boolean guest) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", draft.get("date").asText());
        m.put("workShiftId", draft.get("workShiftId").asLong());
        m.put("specialtyId", draft.get("specialtyId").asLong());
        if (!draft.get("doctorUserId").isNull()) m.put("doctorUserId", draft.get("doctorUserId").asLong());
        if (symptoms != null) m.put("symptoms", symptoms);
        if (guest) {
            m.put("fullName", draft.get("fullName").asText());
            m.put("phone", draft.get("phone").asText());
        }
        return m;
    }

    private Map<String, Object> patientBody(Map<String, Object> other) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", tomorrow.toString());
        m.put("workShiftId", workShiftId);
        m.put("doctorUserId", doctorUserId);
        if (other != null) m.put("other", other);
        return m;
    }

    private static Map<String, Object> ask(String question) {
        return Map.of("messages", List.of(Map.of("role", "user", "content", question)));
    }

    private JsonNode chat(String auth, String question) throws Exception {
        return chat(auth, question, false);
    }

    private JsonNode chat(String auth, String question, boolean usePatientContext) throws Exception {
        REQUESTS.clear();
        Map<String, Object> request = new LinkedHashMap<>(ask(question));
        request.put("usePatientContext", usePatientContext);
        var res = send(post("/api/public/ai/chat"), auth, request);
        assertThat(res.getStatus()).as(body(res)).isEqualTo(200);
        return json.readTree(body(res));
    }

    /** Request gần nhất của một câu hỏi thật (bỏ request làm nóng max_tokens = 1). */
    private static JsonNode lastRequest() {
        List<JsonNode> real = new ArrayList<>(REQUESTS);
        real.removeIf(r -> r.path("max_tokens").asInt(-1) == 1);
        return real.get(real.size() - 1);
    }

    /** Khối lịch trực ở cuối system prompt. */
    private static String scheduleBlock() {
        String system = lastRequest().path("messages").path(0).path("content").asText();
        return system.substring(system.lastIndexOf("Tuần này kết thúc "));
    }

    private long id(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private String text(String sql) {
        return jdbc.queryForObject(sql, String.class);
    }

    private MockHttpServletRequestBuilder withIp(MockHttpServletRequestBuilder req) {
        String remote = ip;
        return req.with(r -> {
            r.setRemoteAddr(remote);
            return r;
        });
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req, String auth, Map<String, Object> body)
            throws Exception {
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (auth != null) req.header("Authorization", auth);
        return mvc.perform(withIp(req)).andReturn().getResponse();
    }

    private static String body(MockHttpServletResponse res) throws Exception {
        return res.getContentAsString(StandardCharsets.UTF_8);
    }

    private String bearer(String login) throws Exception {
        var res = send(post("/api/auth/login"), null, Map.of("login", login, "password", login.equals("admin") ? "admin@123" : DEMO_PASSWORD));
        assertThat(res.getStatus()).as("đăng nhập %s", login).isEqualTo(200);
        return "Bearer " + json.readTree(body(res)).get("accessToken").asText();
    }
}
