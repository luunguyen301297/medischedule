package vn.medischedule.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.security.JwtService;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.support.service.SupportEventHub;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SSE chat CSKH qua cổng thật (Tomcat + filter chain thật, gồm dispatch ASYNC — R3 / TL item 4). MockMvc không chạy lại
 * filter chain khi async như servlet container nên các ca này cần RANDOM_PORT. Sự kiện được ghi trên luồng support-sse
 * riêng → mọi assert về event đều chờ có hạn, không assert ngay sau POST. Mọi request đi từ 127.0.0.1 nên nới giới hạn
 * tạo hội thoại theo IP; giới hạn stream theo IP đặt nhỏ để kiểm được biên.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.support.new-conversations-per-ip=1000",
        "app.support.streams-per-ip=6"})
class SupportChatStreamIntegrationTest {

    private static final String LOCAL_IP = "127.0.0.1";
    private static final int STREAMS_PER_IP = 6;

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired JwtService jwt;
    @Autowired SupportEventHub hub;
    @Autowired ObjectMapper json;

    final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5)).build();
    final String run = Long.toString(System.nanoTime(), 36);
    final List<Long> userIds = new ArrayList<>();
    final List<String> visitorTokens = new ArrayList<>();
    final List<Sse> open = new ArrayList<>();
    String supportA;
    String supportB;
    String doctor;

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
    void setUp() throws Exception {
        drainLocalStreams();
        supportA = jwt.issue(user("sa", RoleCode.SUPPORT));
        supportB = jwt.issue(user("sb", RoleCode.SUPPORT));
        doctor = jwt.issue(user("dr", RoleCode.DOCTOR));
    }

    @AfterEach
    void cleanUp() throws Exception {
        open.forEach(Sse::close);
        drainLocalStreams();
        List<Long> convIds = new ArrayList<>(jdbc.queryForList(
                "SELECT id FROM support_conversations WHERE assignee_id = ANY(?)", Long.class,
                (Object) userIds.toArray(Long[]::new)));
        for (String t : visitorTokens) {
            convIds.addAll(jdbc.queryForList("SELECT id FROM support_conversations WHERE visitor_token_hash = "
                    + "encode(sha256(convert_to(lower(?), 'UTF8')), 'hex')", Long.class, t));
        }
        for (Long id : convIds) {
            jdbc.update("DELETE FROM support_messages WHERE conversation_id = ?", id);
            jdbc.update("DELETE FROM support_conversations WHERE id = ?", id);
        }
        for (Long id : userIds) {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    /** TC-06 (AC-03, GĐ-04): stream khách nhận tin nhân viên, không có tên/id nhân viên; header SSE đúng. */
    @Test
    void customerStreamReceivesAnonymousStaffReply() throws Exception {
        String v = visitor();
        long id = visitorSend(v, "Xin chào");
        Sse s = customerStream(v);
        assertThat(s.status).isEqualTo(200);
        assertThat(s.headers.firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
        assertThat(s.headers.firstValue("Cache-Control").orElse("")).contains("no-cache");
        assertThat(s.headers.firstValue("X-Accel-Buffering").orElse("")).isEqualTo("no");

        staffSend(id, supportA, "Chào bạn, CSKH đây");
        String data = s.await(() -> s.dataOf("message", "Chào bạn, CSKH đây"));
        assertThat(data).contains("\"sender\":\"STAFF\"").doesNotContain("staffName").doesNotContain("staffId");
    }

    /** TC-42, TC-48 (AC-17, 20, TL item 4): stream của SUPPORT nhận tin khách + tóm tắt có tổng chưa đọc, rồi thấy người phụ trách. */
    @Test
    void staffStreamReceivesCustomerMessageAndAssigneeLive() throws Exception {
        Sse s = staffStream(supportB);
        assertThat(s.status).isEqualTo(200);
        String v = visitor();
        long id = visitorSend(v, "Cho hỏi giá khám");
        String msg = s.await(() -> s.dataOf("message", "Cho hỏi giá khám"));
        assertThat(msg).contains("\"sender\":\"CUSTOMER\"");
        String conv = s.await(() -> s.dataOf("conversation", "\"id\":" + id));
        assertThat(conv).contains("\"unreadConversations\"").contains("\"status\":\"NEW\"");

        staffSend(id, supportA, "A nhận khách");
        String staffMsg = s.await(() -> s.dataOf("message", "A nhận khách"));
        assertThat(staffMsg).contains("\"staffName\":\"QA sa\"");
        s.await(() -> s.dataOf("conversation", "\"status\":\"OPEN\"", "\"fullName\":\"QA sa\""));

        // R3: đóng stream phía client rồi server gửi tiếp (ping) → không làm hỏng các request sau
        s.close();
        hub.ping();
        assertThat(get("/api/support/unread-count", supportA).statusCode()).isEqualTo(200);
    }

    /** TC-49 (AC-24): stream nhân viên — bác sĩ 403, không token 401; stream khách với JWT bác sĩ 403. */
    @Test
    void streamAuthorization() throws Exception {
        assertThat(open("/api/support/stream", Map.of("Authorization", "Bearer " + doctor)).status).isEqualTo(403);
        assertThat(open("/api/support/stream", Map.of()).status).isEqualTo(401);
        assertThat(open("/api/public/support/stream", Map.of("Authorization", "Bearer " + doctor,
                "X-Visitor-Token", visitor())).status).isEqualTo(403);
        assertThat(open("/api/public/support/stream", Map.of()).status).isEqualTo(400);
    }

    /** TC-55 (AC-22): đóng hội thoại không đẩy gì tới khách; khách vẫn nhắn tiếp được. */
    @Test
    void closeSendsNothingToCustomer() throws Exception {
        String v = visitor();
        long id = visitorSend(v, "hỏi");
        staffSend(id, supportA, "trả lời");
        Sse s = customerStream(v);
        assertThat(post("/api/support/conversations/" + id + "/close", supportA, null).statusCode()).isEqualTo(200);
        Thread.sleep(2000);
        assertThat(s.events()).isEmpty();
        visitorSend(v, "nhắn lại sau khi đóng");
    }

    /** TC-60: request gửi tin thất bại (400) không phát sự kiện nào. */
    @Test
    void failedSendPublishesNothing() throws Exception {
        String v = visitor();
        long id = visitorSend(v, "hỏi");
        Sse s = staffStream(supportA);
        assertThat(post("/api/support/conversations/" + id + "/messages", supportB, "{\"body\":\"   \"}").statusCode())
                .isEqualTo(400);
        assertThat(post("/api/support/conversations/999999999/messages", supportB, "{\"body\":\"x\"}").statusCode())
                .isEqualTo(404);
        Thread.sleep(1500);
        assertThat(s.events()).isEmpty();
    }

    /** fdbf941: tối đa 3 stream mỗi khoá khách — kết nối thứ 4 đóng kết nối cũ nhất, không chiếm thêm suất IP. */
    @Test
    void fourthStreamOfSameCustomerClosesOldest() throws Exception {
        String v = visitor();
        Sse first = customerStream(v);
        customerStream(v);
        customerStream(v);
        assertThat(streamsOfLocal()).isEqualTo(3);
        Sse fourth = customerStream(v);
        assertThat(fourth.status).isEqualTo(200);
        first.awaitEnd();
        assertThat(streamsOfLocal()).isEqualTo(3);
    }

    /** fdbf941: giới hạn stream khách theo IP → 429 RATE_LIMITED; đóng stream trả suất; kênh nhân viên không giới hạn. */
    @Test
    void customerStreamsPerIpCappedAndSlotReturnedOnClose() throws Exception {
        List<Sse> streams = new ArrayList<>();
        for (int i = 0; i < STREAMS_PER_IP; i++) {
            Sse s = customerStream(visitor());
            assertThat(s.status).isEqualTo(200);
            streams.add(s);
        }
        Sse over = open("/api/public/support/stream", Map.of("X-Visitor-Token", visitor()));
        assertThat(over.status).isEqualTo(429);
        assertThat(over.body()).contains("RATE_LIMITED");

        for (int i = 0; i < STREAMS_PER_IP + 2; i++) {
            assertThat(staffStream(supportA).status).as("stream nhân viên " + i).isEqualTo(200);
        }

        streams.get(0).close();
        long deadline = System.currentTimeMillis() + 10_000;
        while (streamsOfLocal() >= STREAMS_PER_IP && System.currentTimeMillis() < deadline) {
            hub.ping();
            Thread.sleep(200);
        }
        assertThat(streamsOfLocal()).isLessThan(STREAMS_PER_IP);
        assertThat(customerStream(visitor()).status).isEqualTo(200);
    }

    // ---------- tiện ích ----------

    private int streamsOfLocal() {
        Integer n = ReflectionTestUtils.invokeMethod(hub, "streamsOf", LOCAL_IP);
        return n == null ? 0 : n;
    }

    /** Stream của test trước có thể chưa bị server gỡ (chỉ lộ khi ghi) → ping tới khi IP local hết suất bị giữ. */
    private void drainLocalStreams() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (streamsOfLocal() > 0 && System.currentTimeMillis() < deadline) {
            hub.ping();
            Thread.sleep(200);
        }
    }

    private User userEntity(String tag, String role) {
        User u = auth.createUser("qa_scs_" + tag + "_" + run + "@example.com", null, "Qa@12345", "QA " + tag, null, role);
        userIds.add(u.getId());
        return u;
    }

    private User user(String tag, String role) {
        return userEntity(tag, role);
    }

    private String visitor() {
        String t = UUID.randomUUID().toString();
        visitorTokens.add(t);
        return t;
    }

    private long visitorSend(String token, String text) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(uri("/api/public/support/messages"))
                .header("X-Visitor-Token", token).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("body", text)))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM support_conversations WHERE visitor_token_hash = "
                + "encode(sha256(convert_to(lower(?), 'UTF8')), 'hex')", Long.class, token);
    }

    private void staffSend(long id, String token, String text) throws Exception {
        HttpResponse<String> r = post("/api/support/conversations/" + id + "/messages", token,
                json.writeValueAsString(Map.of("body", text)));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    }

    private HttpResponse<String> post(String path, String token, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token);
        if (body != null) {
            b.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        } else {
            b.POST(HttpRequest.BodyPublishers.noBody());
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private Sse customerStream(String token) throws Exception {
        return open("/api/public/support/stream", Map.of("X-Visitor-Token", token));
    }

    private Sse staffStream(String token) throws Exception {
        return open("/api/support/stream", Map.of("Authorization", "Bearer " + token));
    }

    private Sse open(String path, Map<String, String> headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri(path)).header("Accept", "text/event-stream, application/json").GET();
        headers.forEach(b::header);
        HttpResponse<InputStream> r = http.send(b.build(), HttpResponse.BodyHandlers.ofInputStream());
        Sse s = new Sse(r);
        open.add(s);
        return s;
    }

    private URI uri(String path) {
        return URI.create("http://" + LOCAL_IP + ":" + port + path);
    }

    /** Một kết nối SSE: luồng nền đọc từng dòng; {@link #events()} trả các event có tên (bỏ comment ping/connected). */
    static final class Sse {
        final int status;
        final java.net.http.HttpHeaders headers;
        final InputStream in;
        final List<String> lines = new CopyOnWriteArrayList<>();
        volatile boolean ended;

        Sse(HttpResponse<InputStream> r) {
            this.status = r.statusCode();
            this.headers = r.headers();
            this.in = r.body();
            Thread t = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        lines.add(line);
                    }
                } catch (IOException ignored) {
                    // đóng phía client
                } finally {
                    ended = true;
                }
            }, "qa-sse-reader");
            t.setDaemon(true);
            t.start();
        }

        String body() throws InterruptedException {
            awaitEnd();
            return String.join("\n", lines);
        }

        /** Danh sách "tên|data" theo thứ tự nhận. */
        List<String> events() {
            List<String> out = new ArrayList<>();
            String name = null;
            for (String l : lines) {
                if (l.startsWith("event:")) {
                    name = l.substring(6).trim();
                } else if (l.startsWith("data:") && name != null) {
                    out.add(name + "|" + l.substring(5).trim());
                } else if (l.isEmpty()) {
                    name = null;
                }
            }
            return out;
        }

        /** data của event đầu tiên tên {@code name} chứa mọi chuỗi {@code parts}; null nếu chưa có. */
        String dataOf(String name, String... parts) {
            for (String e : events()) {
                if (!e.startsWith(name + "|")) continue;
                String data = e.substring(name.length() + 1);
                boolean all = true;
                for (String p : parts) {
                    all &= data.contains(p);
                }
                if (all) return data;
            }
            return null;
        }

        String await(Supplier<String> probe) throws InterruptedException {
            long deadline = System.currentTimeMillis() + 5_000;
            String v;
            while ((v = probe.get()) == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(v).as("không nhận được event trong 5 giây; đã nhận: " + events()).isNotNull();
            return v;
        }

        void awaitEnd() throws InterruptedException {
            long deadline = System.currentTimeMillis() + 5_000;
            while (!ended && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(ended).as("kết nối chưa đóng").isTrue();
        }

        void close() {
            try {
                in.close();
            } catch (IOException ignored) {
                // bỏ qua
            }
        }
    }
}
