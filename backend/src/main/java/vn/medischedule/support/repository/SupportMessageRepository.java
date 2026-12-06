package vn.medischedule.support.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.support.domain.SenderType;
import vn.medischedule.support.domain.SupportMessage;

import java.time.OffsetDateTime;
import java.util.List;

public interface SupportMessageRepository extends JpaRepository<SupportMessage, Long> {

    /** Trang tin mới nhất (id giảm dần). */
    List<SupportMessage> findByConversationIdOrderByIdDesc(Long conversationId, Pageable pageable);

    /** Trang tin cũ hơn {@code beforeId} (id giảm dần). */
    List<SupportMessage> findByConversationIdAndIdLessThanOrderByIdDesc(Long conversationId, Long beforeId,
                                                                        Pageable pageable);

    /** Đếm tin của một bên gửi từ thời điểm {@code since} (giới hạn tin / phút). */
    long countByConversationIdAndSenderTypeAndCreatedAtAfter(Long conversationId, SenderType senderType,
                                                             OffsetDateTime since);

    /** Đã có nhân viên trả lời chưa (dòng nhắc AC-11 phía khách). */
    boolean existsByConversationIdAndSenderType(Long conversationId, SenderType senderType);
}
