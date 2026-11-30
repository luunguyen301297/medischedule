package vn.medischedule.support.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/** Một tin trong hội thoại CSKH. Không sửa, không xoá (GĐ-10); thứ tự hiển thị theo id. */
@Entity
@Table(name = "support_messages")
@Getter
@NoArgsConstructor
public class SupportMessage {

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** support_conversations.id. */
    @Column(nullable = false)
    private Long conversationId;

    /** CUSTOMER hoặc STAFF. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SenderType senderType;

    /** users.id của nhân viên gửi; null khi khách gửi. */
    private Long staffUserId;

    /** Nội dung văn bản thuần, tối đa 2.000 ký tự. */
    @Column(nullable = false)
    private String body;

    /** Thời điểm gửi. */
    @Column(nullable = false)
    private OffsetDateTime createdAt;

    public SupportMessage(Long conversationId, SenderType senderType, Long staffUserId, String body,
                          OffsetDateTime createdAt) {
        this.conversationId = conversationId;
        this.senderType = senderType;
        this.staffUserId = staffUserId;
        this.body = body;
        this.createdAt = createdAt;
    }

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }
}
