package vn.medischedule;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Lớp cha của mọi *IntegrationTest: chỉ cho chạy trên DB qa_* (HARD-STOPS "An toàn môi trường").
 *
 * <p>Khai báo {@code @DynamicPropertySource} một lần ở đây, không chép vào từng lớp: mỗi bản sao là một khóa cache khác
 * nên Spring dựng một context (kèm pool 10 kết nối) cho mỗi lớp, 12 lớp vượt max_connections 100 của Postgres → CI lỗi
 * "too many clients". Lớp con cùng annotation ({@code @SpringBootTest}, {@code @AutoConfigureMockMvc}, properties,
 * {@code @MockBean}) thì dùng chung một context.
 */
public abstract class QaIntegrationTest {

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
}
