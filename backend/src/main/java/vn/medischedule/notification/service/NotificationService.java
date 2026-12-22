package vn.medischedule.notification.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.dto.NotificationDtos.NotificationItem;
import vn.medischedule.notification.repository.NotificationRepository;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Thông báo trong ứng dụng (kênh IN_APP): module khác gửi qua {@link #sendInApp}, bệnh nhân/nhân viên đọc qua hộp thư. */
@Slf4j
@Service
public class NotificationService {

    static final int MAX_PAGE_SIZE = 50;
    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final NotificationRepository notifications;
    private final ObjectMapper json;
    private final AuthService auth;

    Clock clock = Clock.systemUTC();

    public NotificationService(NotificationRepository notifications, ObjectMapper json) {
        this(notifications, json, null);
    }

    @Autowired
    public NotificationService(NotificationRepository notifications, ObjectMapper json, AuthService auth) {
        this.notifications = notifications;
        this.json = json;
        this.auth = auth;
    }

    /**
     * Ghi một thông báo trong ứng dụng cho tài khoản userId; không qua hàng đợi nên lưu thẳng trạng thái SENT.
     *
     * @param payload đối tượng bất kỳ, serialize thành JSON (null = không có)
     * @return id thông báo vừa tạo
     */
    @Transactional
    public Long sendInApp(long userId, Notification.Type type, Long refId, String content, Object payload,
                          Long createdByUserId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setChannel(Notification.Channel.IN_APP);
        n.setType(type);
        n.setRefId(refId);
        n.setContent(content);
        n.setPayload(payload == null ? null : write(payload));
        n.setStatus(Notification.Status.SENT);
        n.setSentAt(OffsetDateTime.now(clock));
        n.setCreatedByUserId(createdByUserId);
        return notifications.save(n).getId();
    }

    @Transactional
    public boolean sendInAppOnce(long userId, Notification.Type type, Long refId, String content, Object payload,
                                 Long createdByUserId, String dedupeKey) {
        String json = payload == null ? null : write(payload);
        int inserted = notifications.insertInAppOnce(userId, content, type.name(), refId, json, createdByUserId, dedupeKey);
        return inserted > 0;
    }

    /** Gửi thông báo an toàn tới 1 userId: không ném exception làm hỏng giao dịch nghiệp vụ chính. */
    @Transactional
    public void sendInAppSafe(Long userId, Notification.Type type, Long refId, String content, Object payload,
                              Long createdByUserId) {
        if (userId == null) {
            return;
        }
        try {
            sendInApp(userId, type, refId, content, payload, createdByUserId);
        } catch (RuntimeException ex) {
            log.warn("Không gửi được thông báo {} tới userId={}: {}", type, userId, ex.getMessage());
        }
    }

    /** Gửi thông báo an toàn tới tất cả tài khoản đang hoạt động thuộc một vai trò (vd RECEPTIONIST). */
    @Transactional
    public void sendInAppToRoleSafe(String roleCode, Notification.Type type, Long refId, String content, Object payload,
                                    Long createdByUserId) {
        if (auth == null || roleCode == null) {
            return;
        }
        try {
            for (Long uid : auth.activeUserIdsByRole(roleCode)) {
                sendInAppSafe(uid, type, refId, content, payload, createdByUserId);
            }
        } catch (RuntimeException ex) {
            log.warn("Không gửi được thông báo {} tới role={}: {}", type, roleCode, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Page<NotificationItem> inbox(long userId, int page, int size) {
        return inbox(userId, page, size, false);
    }

    @Transactional(readOnly = true)
    public Page<NotificationItem> inbox(long userId, int page, int size, boolean unreadOnly) {
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return notifications.findInbox(userId, unreadOnly, PageRequest.of(Math.max(page, 0), pageSize)).map(this::toItem);
    }

    @Transactional(readOnly = true)
    public long unreadCount(long userId) {
        return notifications.countUnread(userId);
    }

    /** Đánh dấu đã đọc các id thuộc userId; id lạ bị lờ đi (không lộ tồn tại). */
    @Transactional
    public void markRead(long userId, Collection<Long> ids) {
        List<Long> distinct = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return;
        }
        notifications.markRead(userId, distinct, OffsetDateTime.now(clock));
    }

    /** Đánh dấu tất cả thông báo chưa đọc của userId thành đã đọc. */
    @Transactional
    public void markAllRead(long userId) {
        notifications.markAllRead(userId, OffsetDateTime.now(clock));
    }

    @Transactional(readOnly = true)
    public Optional<Notification> findInAppMedication(long userId, Long notificationId) {
        return notifications.findByIdAndUserIdAndChannelAndType(notificationId, userId,
                Notification.Channel.IN_APP, Notification.Type.MEDICATION_REMINDER);
    }

    @Transactional
    public void markMedicationActionHandled(long userId, Long notificationId) {
        notifications.markMedicationActionHandled(userId, notificationId);
    }

    @Transactional(readOnly = true)
    public Optional<Notification> findByDedupeKey(String dedupeKey) {
        return notifications.findByDedupeKey(dedupeKey);
    }

    private NotificationItem toItem(Notification n) {
        return new NotificationItem(n.getId(), n.getType() == null ? null : n.getType().name(), n.getContent(),
                n.getCreatedAt() == null ? null : n.getCreatedAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime(),
                n.getReadAt() != null, read(n.getPayload()));
    }

    private String write(Object payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Không serialize được payload thông báo", e);
        }
    }

    private JsonNode read(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            return json.readTree(payload);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
