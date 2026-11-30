package vn.medischedule.support.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.support.domain.ConversationStatus;
import vn.medischedule.support.domain.SupportConversation;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Optional;

/**
 * Hội thoại CSKH. Mọi thay đổi cột đếm / trạng thái / tin cuối là UPDATE nguyên tử (khách và nhiều nhân viên ghi đồng
 * thời — TL Action Item 2); UPDATE cũng khoá dòng hội thoại tới hết transaction nên tin chèn sau đó có id đúng thứ tự.
 */
public interface SupportConversationRepository extends JpaRepository<SupportConversation, Long> {

    Optional<SupportConversation> findByPatientUserId(Long patientUserId);

    Optional<SupportConversation> findByVisitorTokenHash(String visitorTokenHash);

    /**
     * Tạo hội thoại cho bệnh nhân nếu chưa có; request song song đụng unique index thì bỏ qua (gọi xong đọc lại) — không
     * làm hỏng transaction như bắt DataIntegrityViolationException.
     */
    @Modifying
    @Query(value = "INSERT INTO support_conversations (patient_user_id) VALUES (:userId) ON CONFLICT DO NOTHING",
            nativeQuery = true)
    int insertForPatientIfAbsent(@Param("userId") Long userId);

    /** Như {@link #insertForPatientIfAbsent} cho khách vãng lai. */
    @Modifying
    @Query(value = "INSERT INTO support_conversations (visitor_token_hash) VALUES (:hash) ON CONFLICT DO NOTHING",
            nativeQuery = true)
    int insertForVisitorIfAbsent(@Param("hash") String hash);

    /** Danh sách cho nhân viên, tin mới nhất lên đầu; {@code assigneeId} null = mọi người phụ trách. */
    @Query(value = """
            SELECT c FROM SupportConversation c
            WHERE c.status IN :statuses AND (:assigneeId IS NULL OR c.assigneeId = :assigneeId)
            ORDER BY c.lastMessageAt DESC NULLS LAST, c.id DESC""",
            countQuery = """
            SELECT count(c) FROM SupportConversation c
            WHERE c.status IN :statuses AND (:assigneeId IS NULL OR c.assigneeId = :assigneeId)""")
    Page<SupportConversation> search(@Param("statuses") Collection<ConversationStatus> statuses,
                                     @Param("assigneeId") Long assigneeId, Pageable pageable);

    /** Số hội thoại có tin khách đội CSKH chưa đọc. */
    long countByStaffUnreadGreaterThan(int value);

    /** Khách gửi tin: tăng chưa đọc phía nhân viên; hội thoại đã đóng thì mở lại về NEW, bỏ người phụ trách (AC-10). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE support_conversations SET
                staff_unread = staff_unread + 1,
                status = CASE WHEN status = 'CLOSED' THEN 'NEW' ELSE status END,
                assignee_id = CASE WHEN status = 'CLOSED' THEN NULL ELSE assignee_id END,
                last_message_at = :now, last_message_preview = :preview, updated_at = :now
            WHERE id = :id""", nativeQuery = true)
    int onCustomerMessage(@Param("id") Long id, @Param("now") OffsetDateTime now, @Param("preview") String preview);

    /**
     * Nhận phụ trách có điều kiện (D6): chỉ thành công khi chưa ai phụ trách; hai nhân viên cùng gửi thì người khoá dòng
     * trước thắng, người sau nhận 0.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE support_conversations SET assignee_id = :staffId, status = 'OPEN', updated_at = now()
            WHERE id = :id AND assignee_id IS NULL""", nativeQuery = true)
    int claim(@Param("id") Long id, @Param("staffId") Long staffId);

    /** Nhân viên gửi tin: khách có thêm tin chưa đọc, đội coi như đã đọc; hội thoại đã đóng thì chuyển OPEN. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE support_conversations SET
                customer_unread = customer_unread + 1,
                staff_unread = 0,
                status = CASE WHEN status = 'CLOSED' THEN 'OPEN' ELSE status END,
                last_message_at = :now, last_message_preview = :preview, updated_at = :now
            WHERE id = :id""", nativeQuery = true)
    int onStaffMessage(@Param("id") Long id, @Param("now") OffsetDateTime now, @Param("preview") String preview);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE support_conversations SET staff_unread = 0 WHERE id = :id", nativeQuery = true)
    int markStaffRead(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE support_conversations SET customer_unread = 0 WHERE id = :id", nativeQuery = true)
    int markCustomerRead(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE support_conversations SET status = 'CLOSED', updated_at = now() WHERE id = :id",
            nativeQuery = true)
    int close(@Param("id") Long id);
}
