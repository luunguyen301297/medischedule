package vn.medischedule.commission.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.commission.dto.DoctorIncomeDtos.DisputeRequest;
import vn.medischedule.commission.dto.DoctorIncomeDtos.DoctorIncomeResponse;
import vn.medischedule.commission.service.DoctorIncomeService;

/** Thu nhập, hoa hồng & thưởng của chính bác sĩ đang đăng nhập (D7). */
@RestController
@RequestMapping("/api/doctor/income")
@PreAuthorize("hasRole('DOCTOR')")
@RequiredArgsConstructor
public class DoctorIncomeController {

    private final DoctorIncomeService service;

    @GetMapping
    public DoctorIncomeResponse myIncome(@AuthenticationPrincipal AuthUser me,
                                         @RequestParam(required = false) String month) {
        return service.getMyIncome(me.id(), month);
    }

    @PostMapping("/dispute")
    public DoctorIncomeResponse submitDispute(@AuthenticationPrincipal AuthUser me,
                                              @Valid @RequestBody DisputeRequest req) {
        return service.submitDispute(me.id(), req);
    }
}
