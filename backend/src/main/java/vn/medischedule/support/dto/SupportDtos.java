package vn.medischedule.support.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import vn.medischedule.support.domain.ConversationStatus;
import vn.medischedule.support.domain.SenderType;
import vn.medischedule.support.domain.SupportMessage;

import java.time.OffsetDateTime;
import java.util.List;

/** DTO chat CSKH. Phía khách không bao giờ thấy id / tên nhân viên (GĐ-04). */
public final class SupportDtos {

    private SupportDtos() {}

    public static final int MAX_BODY = 2000;

    public enum CustomerKind { PATIENT, VISITOR }

    public record SendMessageRequest(
            @NotBlank(message = "Nội dung tin không được để trống")
            @Size(max = MAX_BODY, message = "Tin nhắn tối đa 2.000 ký tự") String body) {}

    // ---- Phía khách ----

    /** Tin hiển thị cho khách. */
    public record CustomerMessage(Long id, SenderType sender, String body, OffsetDateTime createdAt) {
        public static CustomerMessage of(SupportMessage m) {
            return new CustomerMessage(m.getId(), m.getSenderType(), m.getBody(), m.getCreatedAt());
        }
    }

    /** {@code staffReplied}: đã có nhân viên trả lời chưa (ẩn dòng nhắc AC-11). */
    public record CustomerConversation(Long id, ConversationStatus status, int customerUnread, boolean staffReplied) {}

    /** {@code conversation} null khi khách chưa nhắn lần nào; {@code messages} cũ → mới. */
    public record CustomerThread(CustomerConversation conversation, List<CustomerMessage> messages, boolean hasMore) {}

    // ---- Phía nhân viên ----

    public record Assignee(Long id, String fullName) {}

    /** {@code customerName} null với khách vãng lai (FE hiện "Khách #id"). */
    public record ConversationSummary(Long id, String customerName, CustomerKind customerKind,
                                      ConversationStatus status, Assignee assignee, OffsetDateTime lastMessageAt,
                                      String lastMessagePreview, int staffUnread) {}

    /** Thông tin khách: bệnh nhân có họ tên, SĐT, email; khách vãng lai chỉ có {@code kind}. */
    public record CustomerInfo(CustomerKind kind, String fullName, String phone, String email) {}

    public record ConversationDetail(ConversationSummary conversation, CustomerInfo customer) {}

    /** Tin hiển thị cho nhân viên: kèm tên nhân viên gửi. */
    public record StaffMessage(Long id, Long conversationId, SenderType sender, String body, OffsetDateTime createdAt,
                               Long staffId, String staffName) {
        public static StaffMessage of(SupportMessage m, String staffName) {
            return new StaffMessage(m.getId(), m.getConversationId(), m.getSenderType(), m.getBody(),
                    m.getCreatedAt(), m.getStaffUserId(), staffName);
        }
    }

    /** {@code messages} cũ → mới. */
    public record StaffMessages(List<StaffMessage> messages, boolean hasMore) {}

    public record UnreadCount(long conversations) {}

    /** Sự kiện SSE "conversation" gửi nhân viên: tóm tắt mới + tổng hội thoại có tin chưa đọc. */
    public record ConversationEvent(ConversationSummary conversation, long unreadConversations) {}
}
