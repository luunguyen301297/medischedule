package vn.medischedule.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Cấu hình riêng của ứng dụng (khóa "app" trong application.yml). */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, List<String> corsOrigins, Admin admin, Minio minio, Support support) {

    public record Jwt(String secret, long ttlMinutes) {}

    public record Admin(String username, String email, String password) {}

    public record Minio(String endpoint, String accessKey, String secretKey, String bucket) {}

    /**
     * Chat CSKH: mỗi IP tạo tối đa {@code newConversationsPerIp} hội thoại vãng lai mới trong {@code ipWindowMinutes} phút;
     * mỗi hội thoại tối đa {@code messagesPerMinute} tin khách / 60 giây; mỗi IP giữ tối đa {@code streamsPerIp} stream SSE khách
     * đồng thời.
     */
    public record Support(int newConversationsPerIp, int ipWindowMinutes, int messagesPerMinute, int streamsPerIp) {}
}
