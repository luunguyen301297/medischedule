package vn.medischedule.aftercare.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.ChronicPlanDetail;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.ChronicPlanSummary;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.HandleAlertRequest;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.MeasurementItem;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.RecordMeasurementRequest;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.UpdateCarePlanRequest;
import vn.medischedule.aftercare.service.DoctorChronicService;
import vn.medischedule.auth.security.AuthUser;

import java.util.List;

/** Giám sát bệnh nhân mạn tính (D6) — chỉ Bác sĩ. */
@RestController
@RequestMapping("/api/doctor/chronic")
@PreAuthorize("hasRole('DOCTOR')")
@RequiredArgsConstructor
public class DoctorChronicController {

    private final DoctorChronicService service;

    @GetMapping("/plans")
    public List<ChronicPlanSummary> plans(@AuthenticationPrincipal AuthUser me,
                                          @RequestParam(required = false) String status) {
        return service.listMyPlans(me.id(), status);
    }

    @GetMapping("/plans/{planId}")
    public ChronicPlanDetail detail(@AuthenticationPrincipal AuthUser me,
                                    @PathVariable Long planId,
                                    @RequestParam(required = false) String metric) {
        return service.detail(me.id(), planId, metric);
    }

    @PostMapping("/plans/{planId}/measurements")
    @ResponseStatus(HttpStatus.CREATED)
    public MeasurementItem recordMeasurement(@AuthenticationPrincipal AuthUser me,
                                             @PathVariable Long planId,
                                             @Valid @RequestBody RecordMeasurementRequest req) {
        return service.recordMeasurement(me.id(), planId, req);
    }

    @PostMapping("/measurements/{measurementId}/handle")
    public MeasurementItem handleAlert(@AuthenticationPrincipal AuthUser me,
                                       @PathVariable Long measurementId,
                                       @Valid @RequestBody HandleAlertRequest req) {
        return service.handleAlert(me.id(), measurementId, req);
    }

    @PutMapping("/plans/{planId}")
    public ChronicPlanSummary updatePlan(@AuthenticationPrincipal AuthUser me,
                                         @PathVariable Long planId,
                                         @Valid @RequestBody UpdateCarePlanRequest req) {
        return service.updatePlan(me.id(), planId, req);
    }
}
