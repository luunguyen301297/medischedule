package vn.medischedule.auth.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.dto.AuthDtos.DoctorSecurityStatusResponse;
import vn.medischedule.auth.dto.AuthDtos.DoctorTwoFactorSetupResponse;
import vn.medischedule.auth.dto.AuthDtos.EnableDoctorTwoFactorRequest;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.auth.service.DoctorAuthService;

/** Bảo mật 2FA TOTP và quản lý thiết bị cố định 30 ngày trong khu Bác sĩ (D0-A, AC-08). */
@RestController
@RequestMapping("/api/doctor/security")
@PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
@RequiredArgsConstructor
public class DoctorSecurityController {

    private final DoctorAuthService doctorAuth;

    @GetMapping("/2fa")
    public DoctorSecurityStatusResponse status(@AuthenticationPrincipal AuthUser me) {
        return doctorAuth.securityStatus(me.id());
    }

    @PostMapping("/2fa/setup")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorTwoFactorSetupResponse setup(@AuthenticationPrincipal AuthUser me) {
        return doctorAuth.startSelfTwoFactorSetup(me.id());
    }

    @PostMapping("/2fa/enable")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorSecurityStatusResponse enable(@AuthenticationPrincipal AuthUser me,
                                               @Valid @RequestBody EnableDoctorTwoFactorRequest req) {
        return doctorAuth.enableSelfTwoFactor(me.id(), req);
    }

    @DeleteMapping("/trusted-devices")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeTrustedDevices(@AuthenticationPrincipal AuthUser me) {
        doctorAuth.revokeMyTrustedDevices(me.id());
    }
}
