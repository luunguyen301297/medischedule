package vn.medischedule.support.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.support.domain.ConversationStatus;
import vn.medischedule.support.dto.SupportDtos.ConversationDetail;
import vn.medischedule.support.dto.SupportDtos.ConversationSummary;
import vn.medischedule.support.dto.SupportDtos.SendMessageRequest;
import vn.medischedule.support.dto.SupportDtos.StaffMessage;
import vn.medischedule.support.dto.SupportDtos.StaffMessages;
import vn.medischedule.support.dto.SupportDtos.UnreadCount;
import vn.medischedule.support.service.SupportChatService;
import vn.medischedule.support.service.SupportEventHub;

/** Chat CSKH phía nhân viên: hàng chung cho SUPPORT và ADMIN (AC-19, AC-24, AC-26). */
@RestController
@RequestMapping("/api/support")
@PreAuthorize("hasAnyRole('ADMIN','SUPPORT')")
@RequiredArgsConstructor
public class SupportStaffController {

    private final SupportChatService service;
    private final SupportEventHub hub;

    /** Danh sách hội thoại; không truyền status = Mới + Đang xử lý. */
    @GetMapping("/conversations")
    public Page<ConversationSummary> list(@AuthenticationPrincipal AuthUser me,
                                          @RequestParam(required = false) ConversationStatus status,
                                          @RequestParam(defaultValue = "false") boolean mine,
                                          @RequestParam(required = false) Integer page,
                                          @RequestParam(required = false) Integer size) {
        return service.list(status, mine, me.id(), page, size);
    }

    /** Chi tiết hội thoại + thông tin khách. */
    @GetMapping("/conversations/{id}")
    public ConversationDetail detail(@PathVariable Long id) {
        return service.detail(id);
    }

    /** Trang tin (cũ → mới) kèm tên nhân viên gửi. */
    @GetMapping("/conversations/{id}/messages")
    public StaffMessages messages(@PathVariable Long id, @RequestParam(required = false) Long before,
                                  @RequestParam(required = false) Integer size) {
        return service.staffMessages(id, before, size);
    }

    /** Nhân viên gửi tin (người đầu tiên được gán phụ trách). */
    @PostMapping("/conversations/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public StaffMessage send(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                             @Valid @RequestBody SendMessageRequest body) {
        return service.sendAsStaff(id, me.id(), body.body());
    }

    /** Đội CSKH đã đọc hội thoại. */
    @PostMapping("/conversations/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable Long id) {
        service.markStaffRead(id);
    }

    /** Đóng hội thoại. */
    @PostMapping("/conversations/{id}/close")
    public ConversationSummary close(@PathVariable Long id) {
        return service.close(id);
    }

    /** Số hội thoại có tin chưa đọc. */
    @GetMapping("/unread-count")
    public UnreadCount unreadCount() {
        return service.unreadCount();
    }

    /** SSE: event 'message' và 'conversation' cho đội CSKH. */
    @GetMapping(value = "/stream", produces = "text/event-stream")
    public ResponseEntity<SseEmitter> stream() {
        return SseHeaders.wrap(hub.subscribeStaff());
    }
}
