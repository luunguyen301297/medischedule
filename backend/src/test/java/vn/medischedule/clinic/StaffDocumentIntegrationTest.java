package vn.medischedule.clinic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import vn.medischedule.common.config.AppProperties;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Tích hợp giấy tờ chuyên môn nhân viên qua HTTP trên DB qa_* + MinIO thật (docker compose).
 * Kịch bản: docs/tests/staff-credentials-test-cases.md. Không @Transactional trên lớp (qa-process, cổng mục 5).
 * RANDOM_PORT để có một ca gọi qua Tomcat thật: MockMvc bỏ qua giới hạn multipart của servlet.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.admin.username=qaadmin",
        "app.admin.email=qaadmin@test.local",
        "app.admin.password=" + StaffDocumentIntegrationTest.ADMIN_PASSWORD
})
@AutoConfigureMockMvc
class StaffDocumentIntegrationTest {

    static final String ADMIN_PASSWORD = "qa-admin@123";
    private static final String DEMO_PASSWORD = "demo@123";
    private static final int MB = 1024 * 1024;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired MinioClient minio;
    @Autowired AppProperties props;
    @LocalServerPort int port;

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

    private String admin;
    private long adminId;
    private long doctorId;
    private final Map<String, String> tokens = new HashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        clean();
        admin = bearer("qaadmin");
        adminId = userId("qaadmin");
        doctorId = userId("bacsi");
        saveProfile(doctorId, Map.of("active", true));
    }

    /** Xoá giấy tờ qua API (để object MinIO cũng bị xoá), rồi xoá tài khoản test tạo bằng SQL. */
    @AfterEach
    void clean() throws Exception {
        if (admin == null) admin = bearer("qaadmin");
        for (Long id : jdbc.queryForList("SELECT id FROM staff_document", Long.class)) {
            send(admin, HttpMethod.DELETE, "/api/admin/staff-documents/" + id);
        }
        jdbc.update("DELETE FROM staff WHERE user_id IN (SELECT id FROM users WHERE email LIKE 'qa-sd-%')");
        jdbc.update("DELETE FROM users WHERE email LIKE 'qa-sd-%'");
    }

    // ---------- AC-01, AC-10: thêm ----------

    @Test
    void addsImageAndPdfAndHidesObjectKey() throws Exception {
        long staffId = staffId(doctorId);
        String[][] files = {
                {"image/png", "LICENSE", "png"}, {"image/jpeg", "DEGREE", "jpg"},
                {"image/webp", "OTHER", "webp"}, {"application/pdf", "LICENSE", "pdf"}};
        for (String[] f : files) {
            Res res = upload(admin, doctorId, f[1], "  CCHN 2024  ", file(f[0], 300));
            assertThat(res.status).as("%s → %s", f[0], res.body).isEqualTo(201);
            assertThat(res.body.get("id").asLong()).isPositive();
            assertThat(res.body.get("type").asText()).isEqualTo(f[1]);
            assertThat(res.body.get("name").asText()).isEqualTo("CCHN 2024");
            assertThat(res.body.get("contentType").asText()).isEqualTo(f[0]);
            assertThat(res.body.get("sizeBytes").asLong()).isEqualTo(300);
            assertThat(res.body.hasNonNull("uploadedAt")).isTrue();
            assertThat(res.body.has("objectKey")).isFalse();
            assertThat(res.body.toString()).doesNotContain("private/");

            var row = jdbc.queryForMap("SELECT object_key, uploaded_by, staff_id FROM staff_document WHERE id = ?",
                    res.body.get("id").asLong());
            String key = (String) row.get("object_key");
            assertThat(key).matches("private/staff-documents/" + staffId + "/[0-9a-f-]{36}\\." + f[2]);
            assertThat(((Number) row.get("uploaded_by")).longValue()).isEqualTo(adminId);
            assertThat(objectExists(key)).isTrue();
        }
    }

    @Test
    void everyStaffRoleHasDocuments() throws Exception {
        long receptionist = userId("letan");
        long pharmacist = userId("duocsi");
        saveProfile(receptionist, Map.of("active", true));
        saveProfile(pharmacist, Map.of("active", true));
        saveProfile(adminId, Map.of("active", true));
        for (long user : List.of(doctorId, receptionist, pharmacist, adminId)) {
            assertThat(upload(admin, user, "DEGREE", "Bằng " + user, file("image/png", 100)).status).isEqualTo(201);
        }
        for (long user : List.of(doctorId, receptionist, pharmacist, adminId)) {
            JsonNode list = list(user);
            assertThat(list).hasSize(1);
            assertThat(list.get(0).get("name").asText()).isEqualTo("Bằng " + user);
        }
    }

    // ---------- AC-02: file sai ----------

    @Test
    void rejectsWrongTypeAndOversizedFiles() throws Exception {
        long before = objectCount(doctorId);
        for (String type : new String[]{"text/plain", "application/msword", null}) {
            Res res = upload(admin, doctorId, "LICENSE", "Sai loại", file(type, 100));
            assertError(res, 400, "INVALID_DOCUMENT_FILE", "Chỉ nhận ảnh JPG, PNG, WEBP hoặc PDF");
        }
        Res big = upload(admin, doctorId, "LICENSE", "Quá cỡ", file("application/pdf", 10 * MB + 1));
        assertError(big, 400, "DOCUMENT_TOO_LARGE", "File tối đa 10 MB");
        assertThat(rows(doctorId)).isZero();
        assertThat(objectCount(doctorId)).isEqualTo(before);

        Res edge = upload(admin, doctorId, "LICENSE", "Đúng 10 MB", file("application/pdf", 10 * MB));
        assertThat(edge.status).as("%s", edge.body).isEqualTo(201);
        assertThat(edge.body.get("sizeBytes").asLong()).isEqualTo(10L * MB);
    }

    /**
     * TC-06: qua Tomcat thật, file 10,5 MB (trên max-file-size 10 MB, dưới max-request-size 11 MB) bị giới hạn multipart
     * chặn trước controller → 400 DOCUMENT_TOO_LARGE. Request > 11 MB thì Tomcat cắt kết nối (ghi chú trong báo cáo).
     */
    @Test
    void fileOverMultipartLimitGivesSameErrorOverRealHttp() throws Exception {
        String boundary = "qa" + System.nanoTime();
        var body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"type\"\r\n\r\nLICENSE\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"name\"\r\n\r\nQua lon\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(new byte[10 * MB + 512 * 1024]);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                        + "/api/admin/staff-profiles/" + doctorId + "/documents"))
                .header("Authorization", admin)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        var res = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
                .send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(res.statusCode()).as("%s", res.body()).isEqualTo(400);
        JsonNode err = json.readTree(res.body());
        assertThat(err.get("code").asText()).isEqualTo("DOCUMENT_TOO_LARGE");
        assertThat(rows(doctorId)).isZero();
    }

    // ---------- AC-03: thiếu thông tin ----------

    @Test
    void validatesNameTypeAndFile() throws Exception {
        long before = objectCount(doctorId);
        assertInvalid(upload(admin, doctorId, "LICENSE", null, file("image/png", 10)), "name");
        assertInvalid(upload(admin, doctorId, "LICENSE", "   ", file("image/png", 10)), "name");
        assertInvalid(upload(admin, doctorId, "LICENSE", "a".repeat(151), file("image/png", 10)), "name");
        assertInvalid(upload(admin, doctorId, null, "Tên", file("image/png", 10)), "type");
        assertInvalid(upload(admin, doctorId, "PASSPORT", "Tên", file("image/png", 10)), "type");
        Res noFile = upload(admin, doctorId, "LICENSE", "Tên", null);
        assertThat(noFile.status).as("%s", noFile.body).isEqualTo(400);
        assertThat(noFile.body.get("code").asText()).isEqualTo("INVALID_DOCUMENT_FILE");
        assertThat(rows(doctorId)).isZero();
        assertThat(objectCount(doctorId)).isEqualTo(before);

        Res max = upload(admin, doctorId, "OTHER", "b".repeat(150), file("image/png", 10));
        assertThat(max.status).as("%s", max.body).isEqualTo(201);
    }

    // ---------- AC-07: tối đa 20 ----------

    @Test
    void rejectsTwentyFirstDocument() throws Exception {
        for (int i = 1; i <= 20; i++) {
            assertThat(upload(admin, doctorId, "OTHER", "GT " + i, file("image/png", 50)).status).isEqualTo(201);
        }
        long before = objectCount(doctorId);
        assertError(upload(admin, doctorId, "OTHER", "GT 21", file("image/png", 50)),
                409, "DOCUMENT_LIMIT_REACHED", "Mỗi nhân viên tối đa 20 giấy tờ");
        assertThat(rows(doctorId)).isEqualTo(20);
        assertThat(objectCount(doctorId)).isEqualTo(before);

        long first = list(doctorId).get(0).get("id").asLong();
        assertThat(send(admin, HttpMethod.DELETE, "/api/admin/staff-documents/" + first).status).isEqualTo(204);
        assertThat(upload(admin, doctorId, "OTHER", "GT 21", file("image/png", 50)).status).isEqualTo(201);
    }

    // ---------- AC-08: chưa có hồ sơ ----------

    @Test
    void profileMustExistBeforeAdding() throws Exception {
        long noProfile = newUser("RECEPTIONIST");
        assertError(upload(admin, noProfile, "LICENSE", "CCHN", file("image/png", 10)),
                404, "STAFF_PROFILE_NOT_FOUND", null);
        assertError(upload(admin, 987654321L, "LICENSE", "CCHN", file("image/png", 10)),
                404, "STAFF_PROFILE_NOT_FOUND", null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_document", Long.class)).isZero();
        Res empty = send(admin, HttpMethod.GET, docsUrl(noProfile));
        assertThat(empty.status).isEqualTo(200);
        assertThat(empty.body).isEmpty();
    }

    // ---------- AC-04, AC-06: xem ----------

    @Test
    void emptyListForProfileWithoutDocuments() throws Exception {
        assertThat(list(doctorId)).isEmpty();
    }

    @Test
    void listsNewestFirstAndServesFileInlineNoStore() throws Exception {
        byte[] png = content(400, (byte) 7);
        byte[] pdf = content(900, (byte) 3);
        long a = id(upload(admin, doctorId, "LICENSE", "Ảnh CCHN", new MockMultipartFile("file", "a.png", "image/png", png)));
        long b = id(upload(admin, doctorId, "DEGREE", "Bằng PDF", new MockMultipartFile("file", "b.pdf", "application/pdf", pdf)));
        long c = id(upload(admin, doctorId, "OTHER", "Khác", file("image/webp", 20)));

        JsonNode list = list(doctorId);
        assertThat(ids(list)).containsExactly(c, b, a);
        JsonNode pdfRow = list.get(1);
        assertThat(pdfRow.get("type").asText()).isEqualTo("DEGREE");
        assertThat(pdfRow.get("name").asText()).isEqualTo("Bằng PDF");
        assertThat(pdfRow.get("contentType").asText()).isEqualTo("application/pdf");
        assertThat(pdfRow.get("sizeBytes").asLong()).isEqualTo(900);
        assertThat(list.toString()).doesNotContain("objectKey").doesNotContain("private/");

        for (Object[] f : new Object[][]{{a, "image/png", png}, {b, "application/pdf", pdf}}) {
            var res = mvc.perform(request(HttpMethod.GET, URI.create("/api/admin/staff-documents/" + f[0] + "/file"))
                    .header("Authorization", admin)).andReturn().getResponse();
            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getContentAsByteArray()).isEqualTo((byte[]) f[2]);
            assertThat(res.getContentType()).isEqualTo(f[1]);
            assertThat(res.getHeader("Content-Disposition")).startsWith("inline");
            assertThat(res.getHeader("Cache-Control")).contains("no-store").contains("private");
        }
        assertError(send(admin, HttpMethod.GET, "/api/admin/staff-documents/987654321/file"),
                404, "DOCUMENT_NOT_FOUND", null);
    }

    // ---------- AC-05: xoá ----------

    @Test
    void deleteRemovesRowObjectAndOldLink() throws Exception {
        long id = id(upload(admin, doctorId, "LICENSE", "Tải nhầm", file("image/png", 64)));
        String key = jdbc.queryForObject("SELECT object_key FROM staff_document WHERE id = ?", String.class, id);
        String fileUrl = "/api/admin/staff-documents/" + id + "/file";
        assertThat(sendRaw(admin, fileUrl)).isEqualTo(200);

        assertThat(send(admin, HttpMethod.DELETE, "/api/admin/staff-documents/" + id).status).isEqualTo(204);
        assertThat(list(doctorId)).isEmpty();
        assertError(send(admin, HttpMethod.GET, fileUrl), 404, "DOCUMENT_NOT_FOUND", null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_document WHERE id = ?", Long.class, id)).isZero();
        assertThat(objectExists(key)).isFalse();

        assertError(send(admin, HttpMethod.DELETE, "/api/admin/staff-documents/" + id), 404, "DOCUMENT_NOT_FOUND", null);
        assertError(send(admin, HttpMethod.DELETE, "/api/admin/staff-documents/987654321"), 404, "DOCUMENT_NOT_FOUND", null);
    }

    // ---------- AC-09: phân quyền, an toàn file ----------

    @Test
    void onlyAdminReachesDocumentEndpoints() throws Exception {
        long id = id(upload(admin, doctorId, "LICENSE", "CCHN", file("image/png", 32)));
        long objects = objectCount(doctorId);
        // bacsi là chính chủ giấy tờ: vẫn bị từ chối.
        List<String> callers = new ArrayList<>(Arrays.asList(null, "bacsi", "letan", "duocsi", "benhnhan"));
        for (String who : callers) {
            String auth = who == null ? null : bearer(who);
            int expected = who == null ? 401 : 403;
            assertThat(send(auth, HttpMethod.GET, docsUrl(doctorId)).status).as("list %s", who).isEqualTo(expected);
            assertThat(upload(auth, doctorId, "LICENSE", "Lén", file("image/png", 10)).status)
                    .as("add %s", who).isEqualTo(expected);
            var file = mvc.perform(withAuth(request(HttpMethod.GET,
                    URI.create("/api/admin/staff-documents/" + id + "/file")), auth)).andReturn().getResponse();
            assertThat(file.getStatus()).as("file %s", who).isEqualTo(expected);
            assertThat(String.valueOf(file.getContentType())).as("file %s", who).doesNotContain("image/png");
            assertThat(send(auth, HttpMethod.DELETE, "/api/admin/staff-documents/" + id).status)
                    .as("delete %s", who).isEqualTo(expected);
        }
        assertThat(rows(doctorId)).isEqualTo(1);
        assertThat(objectCount(doctorId)).isEqualTo(objects);
    }

    @Test
    void privateKeyNotServedPublicly() throws Exception {
        long id = id(upload(admin, doctorId, "LICENSE", "CCHN", file("image/png", 32)));
        String key = jdbc.queryForObject("SELECT object_key FROM staff_document WHERE id = ?", String.class, id);
        for (String url : List.of("/api/public/files/" + key, "/api/public/files/site/../" + key,
                "/api/public/files/site/../private/x", "/api/public/files/site/%2e%2e/" + key)) {
            var res = mvc.perform(request(HttpMethod.GET, URI.create(url))).andReturn().getResponse();
            assertThat(res.getStatus()).as(url).isIn(400, 401, 403, 404);
            assertThat(String.valueOf(res.getContentType())).as(url).doesNotContain("image/png");
        }
    }

    // ---------- Hồi quy: ảnh trang chủ, lưu hồ sơ, migration ----------

    @Test
    void homepageImageStillLimitedToFiveMb() throws Exception {
        for (int size : new int[]{5 * MB + 1, 6 * MB}) {
            assertError(uploadSite(file("image/png", size)), 400, "IMAGE_TOO_LARGE", "Ảnh tối đa 5 MB");
        }
        assertError(uploadSite(file("application/pdf", 100)), 400, "INVALID_IMAGE", null);
        byte[] png = content(5 * MB, (byte) 1);
        Res ok = uploadSite(new MockMultipartFile("file", "a.png", "image/png", png));
        assertThat(ok.status).as("%s", ok.body).isEqualTo(200);
        String url = ok.body.get("url").asText();
        assertThat(url).startsWith("/api/public/files/site/");
        var pub = mvc.perform(request(HttpMethod.GET, URI.create(url))).andReturn().getResponse();
        assertThat(pub.getStatus()).isEqualTo(200);
        assertThat(pub.getContentAsByteArray()).isEqualTo(png);
        minio.removeObject(RemoveObjectArgs.builder().bucket(bucket())
                .object(url.substring("/api/public/files/".length())).build());
    }

    @Test
    void staffProfileSaveStillWorks() throws Exception {
        long specialty = jdbc.queryForObject("SELECT id FROM specialty WHERE active ORDER BY id LIMIT 1", Long.class);
        long docId = id(upload(admin, doctorId, "LICENSE", "CCHN", file("image/png", 16)));
        String license = "QA" + (System.nanoTime() % 100_000_000L);
        var body = new HashMap<String, Object>(Map.of("specialtyId", specialty, "degree", "ThS. BS", "licenseNo", license,
                "acceptsDesignation", true, "active", false, "avatarUrl", "https://example.com/a.png"));
        Res saved = send(admin, HttpMethod.PUT, "/api/admin/staff-profiles/" + doctorId, body);
        assertThat(saved.status).as("%s", saved.body).isEqualTo(200);
        JsonNode got = send(admin, HttpMethod.GET, "/api/admin/staff-profiles/" + doctorId).body;
        assertThat(got.get("specialtyId").asLong()).isEqualTo(specialty);
        assertThat(got.get("degree").asText()).isEqualTo("ThS. BS");
        assertThat(got.get("licenseNo").asText()).isEqualTo(license);
        assertThat(got.get("acceptsDesignation").asBoolean()).isTrue();
        assertThat(got.get("active").asBoolean()).isFalse();
        assertThat(got.get("avatarUrl").asText()).isEqualTo("https://example.com/a.png");
        assertThat(ids(list(doctorId))).containsExactly(docId);

        // Số CCHN trùng bác sĩ khác: 409, hồ sơ người kia không đổi.
        long other = newUser("DOCTOR");
        saveProfile(other, Map.of("active", true, "licenseNo", "QB" + (System.nanoTime() % 100_000_000L)));
        String otherLicense = send(admin, HttpMethod.GET, "/api/admin/staff-profiles/" + other).body.get("licenseNo").asText();
        assertError(send(admin, HttpMethod.PUT, "/api/admin/staff-profiles/" + other, Map.of("active", true, "licenseNo", license)),
                409, "LICENSE_EXISTS", "Số chứng chỉ hành nghề đã tồn tại");
        assertError(send(admin, HttpMethod.PUT, "/api/admin/staff-profiles/" + other, Map.of("active", true, "specialtyId", 987654321)),
                404, "SPECIALTY_NOT_FOUND", null);
        assertThat(send(admin, HttpMethod.GET, "/api/admin/staff-profiles/" + other).body.get("licenseNo").asText())
                .isEqualTo(otherLicense);

        // Lễ tân: ảnh + nghỉ việc lưu được, không có cột chuyên môn; giấy tờ vẫn list được.
        long receptionist = userId("letan");
        saveProfile(receptionist, Map.of("active", true));
        long recDoc = id(upload(admin, receptionist, "OTHER", "Chứng nhận", file("image/png", 16)));
        Res rec = send(admin, HttpMethod.PUT, "/api/admin/staff-profiles/" + receptionist,
                Map.of("active", false, "avatarUrl", "/api/public/files/site/x.png", "licenseNo", "BO-QUA"));
        assertThat(rec.status).as("%s", rec.body).isEqualTo(200);
        assertThat(rec.body.get("active").asBoolean()).isFalse();
        assertThat(rec.body.get("avatarUrl").asText()).isEqualTo("/api/public/files/site/x.png");
        assertThat(rec.body.get("licenseNo").isNull()).isTrue();
        assertThat(ids(list(receptionist))).containsExactly(recDoc);
        saveProfile(receptionist, Map.of("active", true));
    }

    @Test
    void migrationCreatesStaffDocumentTableWithCascade() throws Exception {
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns WHERE table_name = 'staff_document'
                """, String.class)).containsExactlyInAnyOrder("id", "staff_id", "type", "name", "object_key",
                "content_type", "size_bytes", "uploaded_by", "uploaded_at");
        assertThat(jdbc.queryForObject("""
                SELECT confdeltype FROM pg_constraint WHERE conrelid = 'staff_document'::regclass AND contype = 'f'
                  AND confrelid = 'staff'::regclass
                """, String.class)).isEqualTo("c");

        long user = newUser("PHARMACIST");
        saveProfile(user, Map.of("active", true));
        long id = id(upload(admin, user, "DEGREE", "Bằng", file("image/png", 16)));
        String key = jdbc.queryForObject("SELECT object_key FROM staff_document WHERE id = ?", String.class, id);
        jdbc.update("DELETE FROM staff WHERE user_id = ?", user);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_document WHERE id = ?", Long.class, id)).isZero();
        minio.removeObject(RemoveObjectArgs.builder().bucket(bucket()).object(key).build());

        Long staffId = staffId(doctorId);
        for (String bad : List.of("PASSPORT")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO staff_document (staff_id, type, name, object_key, content_type, size_bytes)
                    VALUES (?, ?, 'x', ?, 'image/png', 1)""", staffId, bad, "qa-" + System.nanoTime()))
                    .hasMessageContaining("check");
        }
    }

    // ---------- helpers ----------

    private record Res(int status, JsonNode body) {}

    String bearer(String login) throws Exception {
        String cached = tokens.get(login);
        if (cached != null) return cached;
        String password = "qaadmin".equals(login) ? ADMIN_PASSWORD : DEMO_PASSWORD;
        var res = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("login", login, "password", password))))
                .andReturn().getResponse();
        assertThat(res.getStatus()).as("đăng nhập %s", login).isEqualTo(200);
        String token = "Bearer " + json.readTree(res.getContentAsString(StandardCharsets.UTF_8)).get("accessToken").asText();
        tokens.put(login, token);
        return token;
    }

    private long userId(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, username);
    }

    private long staffId(long userId) {
        return jdbc.queryForObject("SELECT id FROM staff WHERE user_id = ?", Long.class, userId);
    }

    private long newUser(String role) {
        return jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, full_name, role_id, enabled)
                VALUES (?, 'x', 'QA nhân viên', (SELECT id FROM roles WHERE code = ?), TRUE) RETURNING id
                """, Long.class, "qa-sd-" + System.nanoTime() + "@test.local", role);
    }

    private void saveProfile(long userId, Map<String, Object> body) throws Exception {
        Res res = send(admin, HttpMethod.PUT, "/api/admin/staff-profiles/" + userId, body);
        assertThat(res.status).as("lưu hồ sơ %s → %s", userId, res.body).isEqualTo(200);
    }

    private static String docsUrl(long userId) {
        return "/api/admin/staff-profiles/" + userId + "/documents";
    }

    private JsonNode list(long userId) throws Exception {
        Res res = send(admin, HttpMethod.GET, docsUrl(userId));
        assertThat(res.status).as("%s", res.body).isEqualTo(200);
        return res.body;
    }

    private long rows(long userId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM staff_document d JOIN staff s ON s.id = d.staff_id WHERE s.user_id = ?
                """, Long.class, userId);
    }

    private static MockMultipartFile file(String contentType, int size) {
        return new MockMultipartFile("file", "f.bin", contentType, content(size, (byte) 5));
    }

    private static byte[] content(int size, byte fill) {
        byte[] b = new byte[size];
        Arrays.fill(b, fill);
        return b;
    }

    private Res upload(String auth, long userId, String type, String name, MockMultipartFile file) throws Exception {
        MockMultipartHttpServletRequestBuilder req = multipart(URI.create(docsUrl(userId)));
        if (file != null) req.file(file);
        if (type != null) req.param("type", type);
        if (name != null) req.param("name", name);
        return toRes(mvc.perform(withAuth(req, auth)).andReturn().getResponse());
    }

    private Res uploadSite(MockMultipartFile file) throws Exception {
        return toRes(mvc.perform(withAuth(multipart(URI.create("/api/admin/files")).file(file), admin))
                .andReturn().getResponse());
    }

    private static <T extends org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> T withAuth(T req, String auth) {
        if (auth != null) req.header("Authorization", auth);
        return req;
    }

    private Res send(String auth, HttpMethod method, String url) throws Exception {
        return send(auth, method, url, null);
    }

    private Res send(String auth, HttpMethod method, String url, Object body) throws Exception {
        var req = withAuth(request(method, URI.create(url)), auth);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return toRes(mvc.perform(req).andReturn().getResponse());
    }

    private int sendRaw(String auth, String url) throws Exception {
        return mvc.perform(withAuth(request(HttpMethod.GET, URI.create(url)), auth)).andReturn().getResponse().getStatus();
    }

    private Res toRes(org.springframework.mock.web.MockHttpServletResponse res) throws Exception {
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        JsonNode body = null;
        if (!text.isEmpty()) {
            try {
                body = json.readTree(text);
            } catch (Exception e) {
                body = json.getNodeFactory().textNode(text);
            }
        }
        return new Res(res.getStatus(), body);
    }

    private static long id(Res res) {
        assertThat(res.status).as("%s", res.body).isEqualTo(201);
        return res.body.get("id").asLong();
    }

    private static List<Long> ids(JsonNode list) {
        var out = new ArrayList<Long>();
        list.forEach(n -> out.add(n.get("id").asLong()));
        return out;
    }

    private static void assertError(Res res, int status, String code, String message) {
        assertThat(res.status).as("%s", res.body).isEqualTo(status);
        assertThat(res.body.get("code").asText()).isEqualTo(code);
        if (message != null) assertThat(res.body.get("message").asText()).isEqualTo(message);
    }

    private static void assertInvalid(Res res, String field) {
        assertThat(res.status).as("%s", res.body).isEqualTo(400);
        assertThat(res.body.get("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(res.body.path("fields").path(field).asText()).as("%s", res.body).isNotBlank();
    }

    private String bucket() {
        return props.minio().bucket();
    }

    private boolean objectExists(String key) throws Exception {
        try {
            minio.statObject(StatObjectArgs.builder().bucket(bucket()).object(key).build());
            return true;
        } catch (ErrorResponseException e) {
            return false;
        }
    }

    /** Số object MinIO dưới thư mục giấy tờ của nhân viên (staff chưa có thì 0). */
    private long objectCount(long userId) throws Exception {
        List<Long> staff = jdbc.queryForList("SELECT id FROM staff WHERE user_id = ?", Long.class, userId);
        if (staff.isEmpty()) return 0;
        long n = 0;
        for (var item : minio.listObjects(ListObjectsArgs.builder().bucket(bucket())
                .prefix("private/staff-documents/" + staff.get(0) + "/").recursive(true).build())) {
            item.get();
            n++;
        }
        return n;
    }
}
