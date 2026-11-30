package vn.medischedule.booking.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.booking.dto.AppointmentDtos.MyAppointment;
import vn.medischedule.booking.dto.AppointmentDtos.MyAppointments;
import vn.medischedule.booking.dto.AppointmentDtos.PatientCancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.PatientRescheduleRequest;
import vn.medischedule.booking.service.AppointmentService;

/**
 * Khu bệnh nhân "Lịch hẹn của tôi": xem, tự hủy, tự đổi lịch. Người dùng lấy từ JWT, không nhận userId từ client.
 * Thiết kế: docs/design/patient-history-tech-design.md §2.1, §2.2
 */
@RestController
@RequestMapping("/api/patient/appointments")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class PatientAppointmentController {

    private final AppointmentService service;

    @GetMapping
    public MyAppointments list(@AuthenticationPrincipal AuthUser me) {
        return service.myAppointments(me.id());
    }

    @PostMapping("/{id}/cancel")
    public MyAppointment cancel(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                @Valid @RequestBody PatientCancelRequest req) {
        return service.cancelByPatient(me.id(), id, req);
    }

    @PostMapping("/{id}/reschedule")
    public MyAppointment reschedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @Valid @RequestBody PatientRescheduleRequest req) {
        return service.rescheduleByPatient(me.id(), id, req);
    }
}
