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

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Hộp thư trong ứng dụng của một tài khoản, mới nhất trước (dùng idx_notification_inbox). */
    @Query(value = """
            select n from Notification n
            where n.userId = :userId and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
            order by n.createdAt desc, n.id desc
            """,
            countQuery = """
            select count(n) from Notification n
            where n.userId = :userId and n.channel = vn.medischedule.notification.domain.Notification.Channel.IN_APP
            """)
    Page<Notification> findInbox(@Param("userId") Long userId, Pageable pageable);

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
}
