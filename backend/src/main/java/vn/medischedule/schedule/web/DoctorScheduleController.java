package vn.medischedule.schedule.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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
import vn.medischedule.schedule.dto.DoctorScheduleDtos.CreateSwapRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.CreateUnavailableRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.DoctorScheduleOverview;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.ShiftRequestItem;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.SwapCandidateDoctor;
import vn.medischedule.schedule.service.DoctorScheduleService;

import java.time.LocalDate;
import java.util.List;

/** Lịch trực cá nhân của Bác sĩ, đăng ký đổi ca (SWAP) và báo bận đột xuất (UNAVAILABLE) — Use case D4. */
@RestController
@RequestMapping("/api/doctor/schedule")
@PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
@RequiredArgsConstructor
public class DoctorScheduleController {

    private final DoctorScheduleService service;

    @GetMapping
    public DoctorScheduleOverview mySchedule(
            @AuthenticationPrincipal AuthUser me,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.mySchedule(me.id(), from, to);
    }

    @GetMapping("/swap-candidates")
    public List<SwapCandidateDoctor> swapCandidates(
            @AuthenticationPrincipal AuthUser me,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam Long workShiftId) {
        return service.swapCandidates(me.id(), date, workShiftId);
    }

    @PostMapping("/swap-requests")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftRequestItem createSwap(@AuthenticationPrincipal AuthUser me,
                                       @Valid @RequestBody CreateSwapRequest req) {
        return service.createSwapRequest(me.id(), req);
    }

    @PostMapping("/unavailable-requests")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftRequestItem createUnavailable(@AuthenticationPrincipal AuthUser me,
                                              @Valid @RequestBody CreateUnavailableRequest req) {
        return service.createUnavailableRequest(me.id(), req);
    }

    @PostMapping("/requests/{id}/cancel")
    @PreAuthorize("hasRole('DOCTOR')")
    public ShiftRequestItem cancelRequest(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return service.cancelMyRequest(me.id(), id);
    }
}
