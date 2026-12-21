package vn.medischedule.notification.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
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
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.notification.dto.NotificationDtos.MarkReadRequest;
import vn.medischedule.notification.dto.NotificationDtos.NotificationItem;
import vn.medischedule.notification.dto.NotificationDtos.UnreadCount;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderAction;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderActionResponse;
import vn.medischedule.pharmacy.service.MedicationReminderService;

/** Chuông thông báo khu bệnh nhân: mọi truy vấn chỉ trong thông báo của chính tài khoản đang đăng nhập (AC-26). */
@RestController
@RequestMapping("/api/patient/notifications")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class PatientNotificationController {

    private final NotificationService service;
    private final MedicationReminderService medicationReminders;

    @GetMapping
    public Page<NotificationItem> list(@AuthenticationPrincipal AuthUser me,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return service.inbox(me.id(), page, size);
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

    @PostMapping("/{notificationId}/medication-action")
    public ReminderActionResponse medicationAction(@AuthenticationPrincipal AuthUser me,
                                                   @PathVariable Long notificationId,
                                                   @Valid @RequestBody ReminderAction req) {
        return medicationReminders.action(me.id(), notificationId, req);
    }
}
