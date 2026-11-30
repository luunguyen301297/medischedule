package vn.medischedule.notification.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    /** Một thông báo trong chuông khu bệnh nhân; payload là JSON dựng nút hành động (có thể null). */
    public record NotificationItem(Long id, String type, String content, OffsetDateTime createdAt, boolean read,
                                   JsonNode payload) {
    }

    public record UnreadCount(long count) {
    }

    public record MarkReadRequest(@NotNull @Size(max = 100) List<@NotNull Long> ids) {
    }
}
