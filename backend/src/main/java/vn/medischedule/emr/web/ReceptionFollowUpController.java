package vn.medischedule.emr.web;

import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.emr.dto.FollowUpDtos.FollowUpList;
import vn.medischedule.emr.dto.FollowUpDtos.RemindRequest;
import vn.medischedule.emr.dto.FollowUpDtos.RemindResult;
import vn.medischedule.emr.service.FollowUpReminderService;

import java.time.LocalDate;

/**
 * Nhắc tái khám cho ADMIN và RECEPTIONIST. Không đặt dưới /api/admin vì SecurityConfig khóa prefix đó cho ADMIN
 * (tiền lệ ReceptionAppointmentController).
 */
@RestController
@RequestMapping("/api/reception/follow-ups")
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
@RequiredArgsConstructor
public class ReceptionFollowUpController {

    private final FollowUpReminderService service;

    /** from, to bắt buộc (thiếu → 400 INVALID_RANGE ở service). */
    @GetMapping
    public FollowUpList list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(required = false) String q,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size) {
        return service.list(from, to, q, page, size);
    }

    @PostMapping("/remind")
    public RemindResult remind(@AuthenticationPrincipal AuthUser me, @RequestBody RemindRequest req) {
        return service.remind(me, req);
    }
}
