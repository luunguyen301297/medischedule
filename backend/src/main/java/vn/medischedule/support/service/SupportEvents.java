package vn.medischedule.support.service;

import vn.medischedule.support.dto.SupportDtos.ConversationEvent;
import vn.medischedule.support.dto.SupportDtos.CustomerMessage;
import vn.medischedule.support.dto.SupportDtos.StaffMessage;

/**
 * Sự kiện phát bằng ApplicationEventPublisher trong transaction; {@link SupportEventRelay} chỉ đẩy ra SSE sau commit
 * để client không nhận tin chưa lưu.
 */
public final class SupportEvents {

    private SupportEvents() {}

    /** Tên event SSE. */
    public static final String MESSAGE = "message";
    public static final String CONVERSATION = "conversation";

    /** Tin mới: bản cho khách (kênh {@code customerKey}) và bản cho nhân viên. */
    public record MessageCreated(String customerKey, CustomerMessage forCustomer, StaffMessage forStaff) {}

    /** Hội thoại đổi (tin mới, đọc, nhận phụ trách, đóng): chỉ gửi kênh nhân viên. */
    public record ConversationUpdated(ConversationEvent event) {}
}
