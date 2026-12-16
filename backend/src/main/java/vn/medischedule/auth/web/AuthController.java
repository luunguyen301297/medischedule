package vn.medischedule.auth.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.dto.AuthDtos.CompleteDoctorActivationRequest;
import vn.medischedule.auth.dto.AuthDtos.DoctorRecoveryCreateRequest;
import vn.medischedule.auth.dto.AuthDtos.LoginRequest;
import vn.medischedule.auth.dto.AuthDtos.RegisterRequest;
import vn.medischedule.auth.dto.AuthDtos.StartDoctorActivationRequest;
import vn.medischedule.auth.dto.AuthDtos.StartDoctorActivationResponse;
import vn.medischedule.auth.dto.AuthDtos.TokenResponse;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.auth.dto.AuthDtos.VerifyMfaRequest;
import vn.medischedule.auth.repository.UserRepository;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.auth.service.DoctorAuthService;
import vn.medischedule.common.exception.ApiException;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final DoctorAuthService doctorAuth;
    private final UserRepository users;

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest req) {
        return authService.login(req);
    }

    @PostMapping("/login/2fa")
    public TokenResponse verifyTwoFactor(@Valid @RequestBody VerifyMfaRequest req) {
        return doctorAuth.verifyLoginMfa(req);
    }

    @PostMapping("/doctor/activation/start")
    public StartDoctorActivationResponse startDoctorActivation(@Valid @RequestBody StartDoctorActivationRequest req) {
        return doctorAuth.startActivation(req);
    }

    @PostMapping("/doctor/activation/complete")
    public TokenResponse completeDoctorActivation(@Valid @RequestBody CompleteDoctorActivationRequest req) {
        return doctorAuth.completeActivation(req);
    }

    @PostMapping("/doctor/recovery-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> createDoctorRecoveryRequest(@Valid @RequestBody DoctorRecoveryCreateRequest req) {
        doctorAuth.createRecoveryRequest(req);
        return Map.of("message", "Đã gửi yêu cầu hỗ trợ. Quản trị viên sẽ xác minh và cấp lại mã kích hoạt.");
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse register(@Valid @RequestBody RegisterRequest req) {
        return authService.register(req);
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthUser me) {
        return users.findById(me.id())
                .map(UserResponse::of)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Tài khoản không tồn tại"));
    }
}
