package vn.medischedule.auth.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.auth.domain.Role;
import vn.medischedule.auth.domain.TrustedDevice;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.dto.AuthDtos.CompleteDoctorActivationRequest;
import vn.medischedule.auth.dto.AuthDtos.LoginRequest;
import vn.medischedule.auth.dto.AuthDtos.StartDoctorActivationRequest;
import vn.medischedule.auth.dto.AuthDtos.VerifyMfaRequest;
import vn.medischedule.auth.repository.DoctorRecoveryRequestRepository;
import vn.medischedule.auth.repository.TrustedDeviceRepository;
import vn.medischedule.auth.repository.UserRepository;
import vn.medischedule.auth.security.JwtService;
import vn.medischedule.common.config.AppProperties;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.system.service.AuditLogService;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit test chuẩn RFC 6238 TOTP, luồng kích hoạt bác sĩ D0-B, đăng nhập 2FA, ghi nhớ thiết bị 30 ngày & khóa 5 lần sai. */
class TotpAndDoctorAuthServiceTest {

    @Test
    void rfc6238TestVectorAndReplayProtection() {
        TotpService totp = new TotpService();
        // Vector chuẩn RFC 6238 cho SHA1: ASCII "12345678901234567890" tại epoch = 59s -> "287082" (6 chữ số cuối của 94287082)
        String secret = TotpService.encodeBase32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));
        totp.clock = Clock.fixed(Instant.ofEpochSecond(59), ZoneId.of("UTC"));

        String code = totp.currentCode(secret);
        assertThat(code).isEqualTo("287082");

        var matched = totp.verifyCode(secret, "287082", null);
        assertThat(matched).isPresent();
        // Dùng lại cùng mã ở cùng bước thời gian -> bị từ chối (replay protection)
        assertThat(totp.verifyCode(secret, "287082", matched.getAsLong())).isEmpty();
    }

    @Test
    void activationAndTwoFactorLoginWithTrustedDeviceAndLockout() {
        UserRepository users = mock(UserRepository.class);
        TrustedDeviceRepository devices = mock(TrustedDeviceRepository.class);
        DoctorRecoveryRequestRepository recoveries = mock(DoctorRecoveryRequestRepository.class);
        AuthService authService = mock(AuthService.class);
        TotpService totp = new TotpService();
        Instant fixedNow = Instant.parse("2026-12-09T02:00:00Z");
        totp.clock = Clock.fixed(fixedNow, ZoneId.of("UTC"));

        JwtService jwt = new JwtService(new AppProperties(
                new AppProperties.Jwt("0123456789abcdef0123456789abcdef_secret_key", 480),
                List.of("http://localhost:5175"),
                null, null, null));
        var encoder = new BCryptPasswordEncoder();
        AuditLogService audit = mock(AuditLogService.class);
        DoctorLoginResolver resolver = new DoctorLoginResolver() {
            @Override
            public Optional<Long> resolveDoctorUserId(String loginToken) {
                return "BS0018".equalsIgnoreCase(loginToken) ? Optional.of(18L) : Optional.empty();
            }

            @Override
            public Optional<String> formatDoctorCode(Long userId) {
                return Long.valueOf(18L).equals(userId) ? Optional.of("BS0018") : Optional.empty();
            }
        };

        DoctorAuthService service = new DoctorAuthService(
                users, devices, recoveries, authService, totp, jwt, encoder, audit, List.of(resolver));
        service.clock = Clock.fixed(fixedNow, DoctorAuthService.CLINIC_ZONE);

        Role doctorRole = mock(Role.class);
        when(doctorRole.getCode()).thenReturn("DOCTOR");
        User doctor = new User();
        doctor.setId(18L);
        doctor.setEmail("bs.moi@phongkham.vn");
        doctor.setUsername("bs.moi");
        doctor.setFullName("BS. Nguyễn Minh");
        doctor.setRole(doctorRole);
        doctor.setEnabled(true);

        when(users.findById(18L)).thenReturn(Optional.of(doctor));
        when(authService.findByLoginToken("BS0018")).thenReturn(Optional.of(doctor));
        when(devices.save(any())).thenAnswer(i -> i.getArgument(0));

        // 1. Admin tạo bác sĩ -> cấp mã kích hoạt lần đầu
        var issued = service.issueInitialActivationIfDoctor(doctor, 1L);
        assertThat(issued.activationRequired()).isTrue();
        assertThat(issued.activationCode()).startsWith("MS-");
        assertThat(issued.doctorCode()).isEqualTo("BS0018");

        // Chặn đăng nhập thẳng khi chưa kích hoạt lần đầu (AC-02)
        assertThatThrownBy(() -> service.interceptDoctorLogin(doctor, new LoginRequest("BS0018", "temp")))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("DOCTOR_ACTIVATION_REQUIRED");

        // 2. Bước 1 kích hoạt: chấp nhận cả mã không gạch nối chữ thường (TL Action Item #4)
        String lowerNoHyphen = issued.activationCode().replace("-", "").toLowerCase();
        var started = service.startActivation(new StartDoctorActivationRequest("BS0018", lowerNoHyphen));
        assertThat(started.totpSecret()).hasSize(32);
        assertThat(started.otpauthUri()).contains("otpauth://totp/");
        // Token kích hoạt không được JwtService.parse chấp nhận làm access token (TL Action Item #1)
        assertThat(jwt.parse(started.activationSessionToken())).isEmpty();

        // Chưa tích cam kết bảo mật -> bị chặn (AC-04)
        String validOtp = totp.currentCode(started.totpSecret());
        assertThatThrownBy(() -> service.completeActivation(new CompleteDoctorActivationRequest(
                started.activationSessionToken(), "NewPass@123", validOtp, false, false, null)))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("CONFIDENTIALITY_REQUIRED");

        // 3. Hoàn tất kích hoạt thành công
        var activatedToken = service.completeActivation(new CompleteDoctorActivationRequest(
                started.activationSessionToken(), "NewPass@123", validOtp, true, false, null));
        assertThat(activatedToken.accessToken()).isNotBlank();
        assertThat(doctor.isTotpEnabled()).isTrue();
        assertThat(doctor.isActivationRequired()).isFalse();
        assertThat(doctor.getConfidentialityAcceptedAt()).isNotNull();

        // 4. Đăng nhập kế tiếp -> yêu cầu 2FA TOTP (AC-05)
        var challengeOpt = service.interceptDoctorLogin(doctor, new LoginRequest("BS0018", "NewPass@123"));
        assertThat(challengeOpt).isPresent();
        assertThat(challengeOpt.get().mfaRequired()).isTrue();
        String mfaToken = challengeOpt.get().mfaToken();
        assertThat(jwt.parse(mfaToken)).isEmpty();

        // Sang chu kỳ 30s mới để có mã TOTP mới
        Instant nextStep = fixedNow.plusSeconds(31);
        totp.clock = Clock.fixed(nextStep, ZoneId.of("UTC"));
        service.clock = Clock.fixed(nextStep, DoctorAuthService.CLINIC_ZONE);

        // Xác thực 2FA + Ghi nhớ thiết bị 30 ngày (AC-06)
        var verified = service.verifyLoginMfa(new VerifyMfaRequest(
                mfaToken, totp.currentCode(doctor.getTotpSecret()), true, "PC Phòng 101"));
        assertThat(verified.accessToken()).isNotBlank();
        assertThat(verified.trustedDeviceToken()).isNotBlank();

        // Lần đăng nhập tiếp theo kèm trustedDeviceToken -> bỏ qua TOTP
        TrustedDevice savedTd = new TrustedDevice();
        savedTd.setId(99L);
        savedTd.setUserId(18L);
        savedTd.setTokenHash(DoctorAuthService.sha256Hex(verified.trustedDeviceToken()));
        savedTd.setExpiresAt(OffsetDateTime.now(service.clock).plusDays(30));
        when(devices.findByUserIdAndTokenHashAndExpiresAtAfter(
                eq(18L), eq(savedTd.getTokenHash()), any())).thenReturn(Optional.of(savedTd));

        var trustedLogin = service.interceptDoctorLogin(doctor,
                new LoginRequest("BS0018", "NewPass@123", verified.trustedDeviceToken()));
        assertThat(trustedLogin).isPresent();
        assertThat(trustedLogin.get().mfaRequired()).isFalse();
        assertThat(trustedLogin.get().accessToken()).isNotBlank();

        // 5. Nhập sai TOTP 5 lần liên tiếp -> khóa tạm thời 429 MFA_TOO_MANY_ATTEMPTS (AC-07)
        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> service.verifyLoginMfa(new VerifyMfaRequest(mfaToken, "000000", false, null)))
                    .isInstanceOf(ApiException.class)
                    .extracting("code").isEqualTo("INVALID_TOTP_CODE");
        }
        assertThatThrownBy(() -> service.verifyLoginMfa(new VerifyMfaRequest(mfaToken, "000000", false, null)))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("MFA_TOO_MANY_ATTEMPTS");
    }
}
