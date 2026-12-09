package vn.medischedule.booking.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorQueueBoard;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorQueueItem;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorTransferRequest;
import vn.medischedule.booking.dto.DoctorQueueDtos.TransferOptionsResponse;
import vn.medischedule.booking.service.DoctorQueueService;

import java.time.LocalDate;

/** Hàng đợi phòng khám dành cho Bác sĩ (D3). */
@RestController
@RequestMapping("/api/doctor")
@PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")
@RequiredArgsConstructor
public class DoctorQueueController {

    private final DoctorQueueService queue;

    @GetMapping("/queue")
    public DoctorQueueBoard board(@AuthenticationPrincipal AuthUser me,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                  @RequestParam(required = false) Long workShiftId) {
        return queue.board(me.id(), date, workShiftId);
    }

    @PostMapping("/queue/call-next")
    public DoctorQueueItem callNext(@AuthenticationPrincipal AuthUser me,
                                    @RequestParam(required = false) Long workShiftId) {
        return queue.callNext(me.id(), workShiftId);
    }

    @PostMapping("/appointments/{id}/call")
    public DoctorQueueItem call(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return queue.callAppointment(me.id(), id);
    }

    @PostMapping("/appointments/{id}/recall")
    public DoctorQueueItem recall(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return queue.recallPatient(me.id(), id);
    }

    @PostMapping("/appointments/{id}/no-show")
    public DoctorQueueItem markNoShow(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return queue.markNoShow(me.id(), id);
    }

    @GetMapping("/appointments/{id}/transfer-options")
    public TransferOptionsResponse transferOptions(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return queue.transferOptions(me.id(), id);
    }

    @PostMapping("/appointments/{id}/transfer")
    public DoctorQueueItem transfer(@AuthenticationPrincipal AuthUser me,
                                    @PathVariable Long id,
                                    @Valid @RequestBody DoctorTransferRequest req) {
        return queue.transferDoctor(me.id(), id, req);
    }
}
