package vn.medischedule.patient.web;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;

import java.util.List;

/** Khu bệnh nhân: hồ sơ của tài khoản đang đăng nhập (bộ chọn hồ sơ ở trang Lịch sử khám). Chỉ đọc. */
@RestController
@RequestMapping("/api/patient/profiles")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class PatientSelfController {

    private final PatientService patients;

    @GetMapping
    public List<PatientProfile> list(@AuthenticationPrincipal AuthUser me) {
        return patients.byOwner(me.id());
    }
}
