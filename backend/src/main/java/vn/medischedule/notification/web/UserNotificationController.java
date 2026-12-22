package vn.medischedule.notification.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.notification.dto.NotificationDtos.MarkReadRequest;
import vn.medischedule.notification.dto.NotificationDtos.NotificationItem;
import vn.medischedule.notification.dto.NotificationDtos.UnreadCount;
import vn.medischedule.notification.service.NotificationService;

/**
 * Chuông thông báo chung cho mọi tài khoản đã đăng nhập (bác sĩ, nhân viên, bệnh nhân); mọi truy vấn luôn giới hạn
 * theo {@code me.id()} để người dùng chỉ thấy và đánh dấu đã đọc thông báo của chính mình.
 */
@RestController
@RequestMapping("/api/notifications")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class UserNotificationController {

    private final NotificationService service;

    @GetMapping
    public Page<NotificationItem> list(@AuthenticationPrincipal AuthUser me,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return service.inbox(me.id(), page, size, unreadOnly);
    }

    @GetMapping("/unread-count")
    public UnreadCount unreadCount(@AuthenticationPrincipal AuthUser me) {
        return new UnreadCount(service.unreadCount(me.id()));
    }

    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody MarkReadRequest req) {
        service.markRead(me.id(), req.ids());
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll(@AuthenticationPrincipal AuthUser me) {
        service.markAllRead(me.id());
    }
}
