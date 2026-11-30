package vn.medischedule.support.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * Hội thoại chat CSKH của một khách: đúng một trong {@code patientUserId} / {@code visitorTokenHash}. Các cột đếm, trạng
 * thái, tin cuối chỉ đổi bằng UPDATE nguyên tử trong {@code SupportConversationRepository}, không sửa qua entity.
 */
@Entity
@Table(name = "support_conversations")
@Getter
@NoArgsConstructor
public class SupportConversation {

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** users.id của bệnh nhân đã đăng nhập; null với khách vãng lai. */
    private Long patientUserId;

    /** sha256 hex của mã trình duyệt (X-Visitor-Token); null với bệnh nhân. */
    private String visitorTokenHash;

    /** NEW (chưa ai phụ trách) / OPEN (đang xử lý) / CLOSED (đã đóng). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ConversationStatus status;

    /** users.id của nhân viên trả lời đầu tiên. */
    private Long assigneeId;

    /** Số tin khách mà đội CSKH chưa đọc (đếm chung cả đội). */
    private int staffUnread;

    /** Số tin nhân viên mà khách chưa đọc. */
    private int customerUnread;

    /** Thời điểm tin cuối. */
    private OffsetDateTime lastMessageAt;

    /** 200 ký tự đầu của tin cuối. */
    private String lastMessagePreview;

    /** Thời điểm tạo. */
    private OffsetDateTime createdAt;

    /** Thời điểm cập nhật cuối. */
    private OffsetDateTime updatedAt;

    /** Dùng trong test. */
    public SupportConversation(Long id, Long patientUserId, String visitorTokenHash, ConversationStatus status,
                               Long assigneeId, int staffUnread, int customerUnread) {
        this.id = id;
        this.patientUserId = patientUserId;
        this.visitorTokenHash = visitorTokenHash;
        this.status = status;
        this.assigneeId = assigneeId;
        this.staffUnread = staffUnread;
        this.customerUnread = customerUnread;
    }

    public boolean isVisitor() {
        return patientUserId == null;
    }
}
