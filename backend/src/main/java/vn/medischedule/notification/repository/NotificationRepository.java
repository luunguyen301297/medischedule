package vn.medischedule.notification.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.notification.domain.Notification;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Hộp thư trong ứng dụng của một tài khoản, mới nhất trước (dùng idx_notification_inbox). */
    @Query(value = """
            select n from Notification n
            where n.userId = :userId and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
              and (:unreadOnly = false or n.readAt is null)
            order by n.createdAt desc, n.id desc
            """,
            countQuery = """
            select count(n) from Notification n
            where n.userId = :userId and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
              and (:unreadOnly = false or n.readAt is null)
            """)
    Page<Notification> findInbox(@Param("userId") Long userId, @Param("unreadOnly") boolean unreadOnly, Pageable pageable);

    default Page<Notification> findInbox(Long userId, Pageable pageable) {
        return findInbox(userId, false, pageable);
    }

    @Query("""
            select count(n) from Notification n
            where n.userId = :userId and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
              and n.readAt is null
            """)
    long countUnread(@Param("userId") Long userId);

    /** Đánh dấu đã đọc; id không thuộc userId hoặc đã đọc thì không bị đụng tới. */
    @Modifying
    @Query("""
            update Notification n set n.readAt = :now
            where n.id in :ids and n.userId = :userId
              and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
              and n.readAt is null
            """)
    int markRead(@Param("userId") Long userId, @Param("ids") Collection<Long> ids, @Param("now") OffsetDateTime now);

    /** Đánh dấu toàn bộ thông báo chưa đọc của tài khoản thành đã đọc. */
    @Modifying
    @Query("""
            update Notification n set n.readAt = :now
            where n.userId = :userId
              and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
              and n.readAt is null
            """)
    int markAllRead(@Param("userId") Long userId, @Param("now") OffsetDateTime now);

    @Modifying
    @Query(value = """
            INSERT INTO notification (user_id, channel, content, status, created_at, sent_at, type, ref_id, payload,
                                      read_at, created_by_user_id, dedupe_key)
            VALUES (:userId, 'IN_APP', :content, 'SENT', now(), now(), CAST(:type AS varchar), :refId,
                    CAST(:payload AS jsonb), NULL, :createdByUserId, :dedupeKey)
            ON CONFLICT (dedupe_key) WHERE dedupe_key IS NOT NULL DO NOTHING
            """, nativeQuery = true)
    int insertInAppOnce(@Param("userId") Long userId,
                        @Param("content") String content,
                        @Param("type") String type,
                        @Param("refId") Long refId,
                        @Param("payload") String payload,
                        @Param("createdByUserId") Long createdByUserId,
                        @Param("dedupeKey") String dedupeKey);

    Optional<Notification> findByDedupeKey(String dedupeKey);

    Optional<Notification> findByIdAndUserIdAndChannelAndType(Long id, Long userId,
                                                               Notification.Channel channel,
                                                               Notification.Type type);

    @Modifying
    @Query(value = """
            UPDATE notification
            SET payload = jsonb_set(COALESCE(payload, '{}'::jsonb), '{actionRequired}', 'false'::jsonb, true)
            WHERE id = :id AND user_id = :userId AND channel = 'IN_APP' AND type = 'MEDICATION_REMINDER'
            """, nativeQuery = true)
    int markMedicationActionHandled(@Param("userId") Long userId, @Param("id") Long id);
}
