package vn.medischedule.auth.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.domain.DoctorRecoveryRequest;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.domain.TrustedDevice;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.dto.AuthDtos.AdminUserActivationResponse;
import vn.medischedule.auth.dto.AuthDtos.CompleteDoctorActivationRequest;
import vn.medischedule.auth.dto.AuthDtos.DoctorRecoveryCreateRequest;
import vn.medischedule.auth.dto.AuthDtos.DoctorRecoveryRow;
import vn.medischedule.auth.dto.AuthDtos.DoctorSecurityStatusResponse;
import vn.medischedule.auth.dto.AuthDtos.DoctorTwoFactorSetupResponse;
import vn.medischedule.auth.dto.AuthDtos.EnableDoctorTwoFactorRequest;
import vn.medischedule.auth.dto.AuthDtos.LoginRequest;
import vn.medischedule.auth.dto.AuthDtos.ResolveDoctorRecoveryRequest;
import vn.medischedule.auth.dto.AuthDtos.StartDoctorActivationRequest;
import vn.medischedule.auth.dto.AuthDtos.StartDoctorActivationResponse;
import vn.medischedule.auth.dto.AuthDtos.TokenResponse;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.auth.dto.AuthDtos.VerifyMfaRequest;
import vn.medischedule.auth.repository.DoctorRecoveryRequestRepository;
import vn.medischedule.auth.repository.TrustedDeviceRepository;
import vn.medischedule.auth.repository.UserRepository;
import vn.medischedule.auth.security.JwtService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.system.service.AuditLogService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Xác thực chuyên biệt cho Bác sĩ (D0-A, D0-B):
 *   - Sinh & kiểm chứng Mã kích hoạt 1 lần (72h, lưu SHA-256).
 *   - Kích hoạt tài khoản lần đầu: đặt mật khẩu mới + thiết lập 2FA TOTP + cam kết bảo mật bệnh án.
 *   - Xác thực đăng nhập 2FA TOTP, chống brute-force 5 lần/5 phút, ghi nhớ thiết bị cố định 30 ngày.
 *   - Tự bật 2FA cho tài khoản bác sĩ cũ/demo & yêu cầu khôi phục khi mất thiết bị 2FA.
 */
@Service
@Transactional
public class DoctorAuthService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Duration ACTIVATION_CODE_TTL = Duration.ofHours(72);
    static final Duration ACTIVATION_SESSION_TTL = Duration.ofMinutes(15);
    static final Duration MFA_CHALLENGE_TTL = Duration.ofMinutes(5);
    static final Duration TRUSTED_DEVICE_TTL = Duration.ofDays(30);
    static final Duration LOCKOUT_WINDOW = Duration.ofMinutes(5);
    static final int MAX_MFA_FAILURES = 5;

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final TrustedDeviceRepository trustedDevices;
    private final DoctorRecoveryRequestRepository recoveryRequests;
    private final AuthService authService;
    private final TotpService totp;
    private final JwtService jwt;
    private final PasswordEncoder encoder;
    private final AuditLogService audit;
    private final List<DoctorLoginResolver> doctorResolvers;

    Clock clock = Clock.system(CLINIC_ZONE);

    private record FailureWindow(int count, Instant expiresAt) {}
    private final Map<Long, FailureWindow> mfaFailures = new ConcurrentHashMap<>();

    @Autowired
    public DoctorAuthService(UserRepository users,
                             TrustedDeviceRepository trustedDevices,
                             DoctorRecoveryRequestRepository recoveryRequests,
                             AuthService authService,
                             TotpService totp,
                             JwtService jwt,
                             PasswordEncoder encoder,
                             AuditLogService audit,
                             @Autowired(required = false) List<DoctorLoginResolver> doctorResolvers) {
        this.users = users;
        this.trustedDevices = trustedDevices;
        this.recoveryRequests = recoveryRequests;
        this.authService = authService;
        this.totp = totp;
        this.jwt = jwt;
        this.encoder = encoder;
        this.audit = audit;
        this.doctorResolvers = doctorResolvers == null ? List.of() : doctorResolvers;
    }

    /**
     * Đón bước đăng nhập của tài khoản DOCTOR sau khi đã kiểm tra đúng mật khẩu và enabled = true:
     *   - Nếu đang chờ kích hoạt lần đầu -> ném 403 DOCTOR_ACTIVATION_REQUIRED (AC-02).
     *   - Nếu đã bật 2FA: có thẻ thiết bị 30 ngày hợp lệ -> cấp token ngay; chưa có -> trả mfaRequired = true (AC-05, AC-06).
     *   - Nếu chưa bật 2FA và không bắt buộc kích hoạt (tài khoản cũ/demo bacsi) -> trả Optional.empty() để AuthService cấp token thường (AC-08).
     */
    public Optional<TokenResponse> interceptDoctorLogin(User user, LoginRequest req) {
        if (user.isActivationRequired()) {
            String hint = user.getUsername() != null ? user.getUsername() : user.getEmail();
            throw new ApiException(HttpStatus.FORBIDDEN, "DOCTOR_ACTIVATION_REQUIRED",
                    "Tài khoản bác sĩ chưa kích hoạt lần đầu. Vui lòng nhập mã kích hoạt để đặt mật khẩu mới và thiết lập 2FA.",
                    Map.of("login", hint));
        }
        if (!user.isTotpEnabled()) {
            return Optional.empty();
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        String rawDeviceToken = req.trustedDeviceToken();
        if (rawDeviceToken != null && !rawDeviceToken.isBlank()) {
            Optional<TrustedDevice> trusted = trustedDevices.findByUserIdAndTokenHashAndExpiresAtAfter(
                    user.getId(), sha256Hex(rawDeviceToken.trim()), now);
            if (trusted.isPresent()) {
                trusted.get().setLastUsedAt(now);
                user.setLastLoginAt(now);
                audit.log(user.getId(), "DOCTOR_TRUSTED_LOGIN", "users", user.getId(),
                        Map.of("deviceId", trusted.get().getId()));
                return Optional.of(new TokenResponse(
                        jwt.issue(user), "Bearer", jwt.ttlSeconds(), UserResponse.of(user),
                        false, null, rawDeviceToken.trim()));
            }
        }
        String mfaToken = jwt.issuePurposeToken(user.getId(), JwtService.PURPOSE_MFA, MFA_CHALLENGE_TTL);
        return Optional.of(TokenResponse.mfaChallenge(mfaToken, UserResponse.of(user)));
    }

    /** Bước 2 của đăng nhập bác sĩ: kiểm chứng mã 6 chữ số TOTP và tùy chọn ghi nhớ thiết bị 30 ngày (AC-06, AC-07). */
    public TokenResponse verifyLoginMfa(VerifyMfaRequest req) {
        Long userId = jwt.parsePurposeToken(req.mfaToken(), JwtService.PURPOSE_MFA)
                .orElseThrow(() -> ApiException.unauthorized("MFA_SESSION_EXPIRED",
                        "Phiên xác thực 2FA đã hết hạn (5 phút). Vui lòng đăng nhập lại."));
        checkNotLocked(userId);

        User user = requireActiveDoctorAccount(userId);
        if (user.isActivationRequired() || !user.isTotpEnabled() || user.getTotpSecret() == null) {
            throw ApiException.badRequest("MFA_NOT_CONFIGURED", "Tài khoản chưa hoàn tất thiết lập 2FA");
        }

        OptionalLong matchedStep = totp.verifyCode(user.getTotpSecret(), req.totpCode(), user.getLastTotpStep());
        if (matchedStep.isEmpty()) {
            int attempts = recordFailure(userId);
            if (attempts >= MAX_MFA_FAILURES) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MFA_TOO_MANY_ATTEMPTS",
                        "Nhập sai mã TOTP quá 5 lần liên tiếp. Vui lòng chờ 5 phút và đăng nhập lại từ đầu.");
            }
            throw ApiException.unauthorized("INVALID_TOTP_CODE",
                    "Mã TOTP không đúng hoặc đã được sử dụng (còn %d lần thử)".formatted(MAX_MFA_FAILURES - attempts));
        }

        clearFailures(userId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        user.setLastTotpStep(matchedStep.getAsLong());
        user.setLastLoginAt(now);

        String deviceToken = null;
        if (req.rememberDevice()) {
            deviceToken = issueTrustedDevice(user.getId(), req.deviceLabel(), now);
        }
        audit.log(user.getId(), "DOCTOR_2FA_LOGIN", "users", user.getId(),
                Map.of("rememberDevice", req.rememberDevice()));
        return new TokenResponse(jwt.issue(user), "Bearer", jwt.ttlSeconds(), UserResponse.of(user),
                false, null, deviceToken);
    }

    /** Admin tạo tài khoản nhân sự: nếu là DOCTOR thì bật cờ chờ kích hoạt lần đầu và sinh Mã kích hoạt 72h (AC-01). */
    public UserResponse issueInitialActivationIfDoctor(User created, Long adminId) {
        if (!RoleCode.DOCTOR.equals(created.getRole().getCode())) {
            return UserResponse.of(created);
        }
        AdminUserActivationResponse res = resetAndIssueActivationCode(created, adminId, "DOCTOR_ACTIVATION_ISSUED");
        return res.user().withActivation(res.doctorCode(), res.activationCode(), res.activationExpiresAt());
    }

    /** Admin cấp lại mã kích hoạt & đặt lại 2FA cho bác sĩ (xóa TOTP cũ + thu hồi mọi thiết bị 30 ngày — AC-09). */
    public AdminUserActivationResponse resetDoctorAuthByAdmin(Long targetUserId, Long adminId) {
        User u = users.findById(targetUserId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Tài khoản không tồn tại"));
        if (!RoleCode.DOCTOR.equals(u.getRole().getCode())) {
            throw ApiException.badRequest("NOT_DOCTOR_ACCOUNT", "Chỉ tài khoản Bác sĩ mới áp dụng kích hoạt 2FA chuyên môn");
        }
        return resetAndIssueActivationCode(u, adminId, "DOCTOR_AUTH_RESET");
    }

    private AdminUserActivationResponse resetAndIssueActivationCode(User doctor, Long adminId, String auditAction) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime expiresAt = now.plus(ACTIVATION_CODE_TTL);
        String formattedCode = generateActivationCode();
        String normalizedCode = normalizeActivationCode(formattedCode);

        doctor.setTotpEnabled(false);
        doctor.setTotpSecret(null);
        doctor.setTotpPendingSecret(null);
        doctor.setLastTotpStep(null);
        doctor.setActivationRequired(true);
        doctor.setActivationCodeHash(sha256Hex(normalizedCode));
        doctor.setActivationExpiresAt(expiresAt);
        trustedDevices.deleteByUserId(doctor.getId());
        clearFailures(doctor.getId());
        users.flush();

        String docCode = ensureDoctorCode(doctor);
        audit.log(adminId, auditAction, "users", doctor.getId(),
                Map.of("expiresAt", expiresAt.toString()));
        return new AdminUserActivationResponse(UserResponse.of(doctor), docCode, formattedCode, expiresAt);
    }

    /** Bước 1 kích hoạt lần đầu (D0-B): xác minh định danh + Mã kích hoạt 1 lần, sinh secret/QR TOTP (AC-03, AC-04). */
    public StartDoctorActivationResponse startActivation(StartDoctorActivationRequest req) {
        User doctor = authService.findByLoginToken(req.login())
                .filter(u -> RoleCode.DOCTOR.equals(u.getRole().getCode()))
                .orElseThrow(() -> ApiException.unauthorized("INVALID_ACTIVATION_CODE",
                        "Thông tin định danh hoặc mã kích hoạt không đúng"));
        if (!doctor.isEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Tài khoản đã bị khóa");
        }
        checkNotLocked(doctor.getId());
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (!doctor.isActivationRequired()
                || doctor.getActivationCodeHash() == null
                || doctor.getActivationExpiresAt() == null) {
            throw ApiException.badRequest("ACTIVATION_NOT_PENDING",
                    "Tài khoản này đã được kích hoạt hoặc chưa được cấp mã kích hoạt mới");
        }
        if (!doctor.getActivationExpiresAt().isAfter(now)) {
            throw ApiException.unauthorized("ACTIVATION_CODE_EXPIRED",
                    "Mã kích hoạt đã hết hạn (72 giờ). Vui lòng liên hệ quản trị viên cấp lại mã mới.");
        }
        String inputHash = sha256Hex(normalizeActivationCode(req.activationCode()));
        if (!MessageDigest.isEqual(
                doctor.getActivationCodeHash().getBytes(StandardCharsets.UTF_8),
                inputHash.getBytes(StandardCharsets.UTF_8))) {
            recordFailure(doctor.getId());
            throw ApiException.unauthorized("INVALID_ACTIVATION_CODE",
                    "Thông tin định danh hoặc mã kích hoạt không đúng");
        }

        String secret = doctor.getTotpPendingSecret();
        if (secret == null || secret.isBlank()) {
            secret = totp.generateSecret();
            doctor.setTotpPendingSecret(secret);
        }
        String docCode = doctorCodeOf(doctor.getId());
        String label = doctor.getUsername() != null ? doctor.getUsername() : doctor.getEmail();
        String uri = totp.buildOtpAuthUri(label, secret);
        String sessionToken = jwt.issuePurposeToken(doctor.getId(), JwtService.PURPOSE_DOCTOR_ACTIVATE, ACTIVATION_SESSION_TTL);
        return new StartDoctorActivationResponse(sessionToken, doctor.getFullName(), doctor.getEmail(),
                doctor.getUsername(), docCode, secret, uri);
    }

    /** Bước 2 kích hoạt lần đầu (D0-B): đặt mật khẩu mới + kiểm chứng TOTP + ký cam kết bảo mật bệnh án (AC-03, AC-04). */
    public TokenResponse completeActivation(CompleteDoctorActivationRequest req) {
        if (!req.acceptedConfidentiality()) {
            throw ApiException.badRequest("CONFIDENTIALITY_REQUIRED",
                    "Bác sĩ phải xác nhận đồng ý Cam kết bảo mật bệnh án để kích hoạt tài khoản");
        }
        Long userId = jwt.parsePurposeToken(req.activationSessionToken(), JwtService.PURPOSE_DOCTOR_ACTIVATE)
                .orElseThrow(() -> ApiException.unauthorized("ACTIVATION_SESSION_EXPIRED",
                        "Phiên kích hoạt đã hết hạn (15 phút). Vui lòng nhập lại mã kích hoạt."));
        checkNotLocked(userId);

        User doctor = requireActiveDoctorAccount(userId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (!doctor.isActivationRequired()
                || doctor.getActivationCodeHash() == null
                || doctor.getActivationExpiresAt() == null
                || !doctor.getActivationExpiresAt().isAfter(now)
                || doctor.getTotpPendingSecret() == null) {
            throw ApiException.unauthorized("ACTIVATION_NOT_PENDING",
                    "Mã kích hoạt không còn hiệu lực. Vui lòng liên hệ quản trị viên.");
        }

        OptionalLong matchedStep = totp.verifyCode(doctor.getTotpPendingSecret(), req.totpCode(), doctor.getLastTotpStep());
        if (matchedStep.isEmpty()) {
            int attempts = recordFailure(userId);
            if (attempts >= MAX_MFA_FAILURES) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MFA_TOO_MANY_ATTEMPTS",
                        "Nhập sai mã TOTP quá 5 lần. Vui lòng chờ 5 phút rồi thử lại.");
            }
            throw ApiException.badRequest("INVALID_TOTP_CODE",
                    "Mã xác thực 6 chữ số không khớp với khóa TOTP. Hãy kiểm tra đồng hồ điện thoại và nhập mã mới.");
        }

        clearFailures(userId);
        doctor.setPasswordHash(encoder.encode(req.newPassword()));
        doctor.setTotpSecret(doctor.getTotpPendingSecret());
        doctor.setTotpPendingSecret(null);
        doctor.setTotpEnabled(true);
        doctor.setActivationRequired(false);
        doctor.setActivationCodeHash(null);
        doctor.setActivationExpiresAt(null);
        doctor.setConfidentialityAcceptedAt(now);
        doctor.setLastTotpStep(matchedStep.getAsLong());
        doctor.setLastLoginAt(now);
        trustedDevices.deleteByUserId(userId);

        String deviceToken = null;
        if (req.rememberDevice()) {
            deviceToken = issueTrustedDevice(userId, req.deviceLabel(), now);
        }
        audit.log(userId, "DOCTOR_ACCOUNT_ACTIVATED", "users", userId,
                Map.of("confidentialityAccepted", true, "rememberDevice", req.rememberDevice()));
        return new TokenResponse(jwt.issue(doctor), "Bearer", jwt.ttlSeconds(), UserResponse.of(doctor),
                false, null, deviceToken);
    }

    /** Bác sĩ gửi yêu cầu Quên mật khẩu / mất thiết bị 2FA từ màn đăng nhập (AC-09). */
    public void createRecoveryRequest(DoctorRecoveryCreateRequest req) {
        User doctor = authService.findByLoginToken(req.login())
                .filter(u -> RoleCode.DOCTOR.equals(u.getRole().getCode()))
                .orElseThrow(() -> ApiException.notFound("DOCTOR_ACCOUNT_NOT_FOUND",
                        "Không tìm thấy tài khoản Bác sĩ khớp định danh đã nhập"));
        if (recoveryRequests.existsByUserIdAndStatus(doctor.getId(), DoctorRecoveryRequest.Status.PENDING)) {
            throw new ApiException(HttpStatus.CONFLICT, "RECOVERY_REQUEST_EXISTS",
                    "Tài khoản này đã có yêu cầu cấp lại đang chờ Quản trị viên xác minh");
        }
        DoctorRecoveryRequest r = new DoctorRecoveryRequest();
        r.setUserId(doctor.getId());
        r.setLoginInput(req.login().trim());
        r.setReason(req.reason().trim());
        r.setStatus(DoctorRecoveryRequest.Status.PENDING);
        recoveryRequests.save(r);
        audit.log(doctor.getId(), "DOCTOR_RECOVERY_REQUESTED", "doctor_recovery_request", r.getId(),
                Map.of("loginInput", r.getLoginInput()));
    }

    @Transactional(readOnly = true)
    public long pendingRecoveryCount() {
        return recoveryRequests.countByStatus(DoctorRecoveryRequest.Status.PENDING);
    }

    @Transactional(readOnly = true)
    public List<DoctorRecoveryRow> listRecoveryRequests(String status) {
        List<DoctorRecoveryRequest> list;
        if (status == null || status.isBlank()) {
            list = recoveryRequests.findAllByOrderByCreatedAtDesc();
        } else {
            DoctorRecoveryRequest.Status st;
            try {
                st = DoctorRecoveryRequest.Status.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("STATUS_INVALID", "Trạng thái yêu cầu không hợp lệ");
            }
            list = recoveryRequests.findByStatusOrderByCreatedAtDesc(st);
        }
        Map<Long, User> userMap = users.findAllById(list.stream().map(DoctorRecoveryRequest::getUserId).toList())
                .stream().collect(java.util.stream.Collectors.toMap(User::getId, u -> u));
        return list.stream().map(r -> {
            User u = userMap.get(r.getUserId());
            return new DoctorRecoveryRow(
                    r.getId(),
                    r.getUserId(),
                    u == null ? "(không rõ)" : u.getFullName(),
                    u == null ? null : u.getEmail(),
                    u == null ? null : u.getUsername(),
                    doctorCodeOf(r.getUserId()),
                    r.getLoginInput(),
                    r.getReason(),
                    r.getStatus().name(),
                    r.getHandledNote(),
                    r.getHandledAt(),
                    r.getCreatedAt());
        }).toList();
    }

    /** Admin xử lý yêu cầu khôi phục mật khẩu/2FA: RESET sinh mã kích hoạt mới hoặc DISMISS từ chối (AC-09). */
    public AdminUserActivationResponse resolveRecoveryRequest(Long requestId, Long adminId, ResolveDoctorRecoveryRequest req) {
        DoctorRecoveryRequest r = recoveryRequests.findById(requestId)
                .orElseThrow(() -> ApiException.notFound("RECOVERY_REQUEST_NOT_FOUND", "Yêu cầu khôi phục không tồn tại"));
        if (r.getStatus() != DoctorRecoveryRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "RECOVERY_ALREADY_HANDLED", "Yêu cầu này đã được xử lý trước đó");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        r.setHandledBy(adminId);
        r.setHandledAt(now);
        r.setHandledNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());

        User doctor = users.findById(r.getUserId())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Tài khoản bác sĩ không tồn tại"));
        if ("DISMISS".equals(req.action())) {
            if (r.getHandledNote() == null) {
                throw ApiException.badRequest("NOTE_REQUIRED", "Nhập lý do từ chối yêu cầu khôi phục");
            }
            r.setStatus(DoctorRecoveryRequest.Status.DISMISSED);
            return new AdminUserActivationResponse(UserResponse.of(doctor), doctorCodeOf(doctor.getId()), null, null);
        }
        r.setStatus(DoctorRecoveryRequest.Status.RESOLVED);
        return resetAndIssueActivationCode(doctor, adminId, "DOCTOR_RECOVERY_RESOLVED");
    }

    // ---------- Tự thiết lập 2FA & quản lý thiết bị 30 ngày trong khu Bác sĩ (AC-08) ----------

    @Transactional(readOnly = true)
    public DoctorSecurityStatusResponse securityStatus(Long userId) {
        User u = users.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Tài khoản không tồn tại"));
        long activeDevices = trustedDevices.countByUserIdAndExpiresAtAfter(userId, OffsetDateTime.now(clock));
        return new DoctorSecurityStatusResponse(
                u.getId(), u.getFullName(), u.getEmail(), u.getUsername(), doctorCodeOf(u.getId()),
                u.isTotpEnabled(), u.getConfidentialityAcceptedAt(), activeDevices);
    }

    public DoctorTwoFactorSetupResponse startSelfTwoFactorSetup(Long userId) {
        User doctor = requireActiveDoctorAccount(userId);
        if (doctor.isTotpEnabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "TOTP_ALREADY_ENABLED",
                    "Tài khoản đã bật xác thực 2 lớp TOTP. Muốn đổi thiết bị hãy liên hệ Quản trị viên đặt lại 2FA.");
        }
        String secret = totp.generateSecret();
        doctor.setTotpPendingSecret(secret);
        String label = doctor.getUsername() != null ? doctor.getUsername() : doctor.getEmail();
        return new DoctorTwoFactorSetupResponse(secret, totp.buildOtpAuthUri(label, secret));
    }

    public DoctorSecurityStatusResponse enableSelfTwoFactor(Long userId, EnableDoctorTwoFactorRequest req) {
        if (!req.acceptedConfidentiality()) {
            throw ApiException.badRequest("CONFIDENTIALITY_REQUIRED",
                    "Vui lòng tích đồng ý Cam kết bảo mật bệnh án");
        }
        User doctor = requireActiveDoctorAccount(userId);
        if (doctor.isTotpEnabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "TOTP_ALREADY_ENABLED", "Tài khoản đã bật 2FA TOTP");
        }
        checkNotLocked(userId);
        if (doctor.getPasswordHash() == null || !encoder.matches(req.currentPassword(), doctor.getPasswordHash())) {
            recordFailure(userId);
            throw ApiException.badRequest("BAD_CREDENTIALS", "Mật khẩu hiện tại không đúng");
        }
        if (doctor.getTotpPendingSecret() == null) {
            throw ApiException.badRequest("TOTP_SETUP_NOT_STARTED", "Vui lòng bấm khởi tạo mã QR trước khi xác nhận");
        }
        OptionalLong matchedStep = totp.verifyCode(doctor.getTotpPendingSecret(), req.totpCode(), doctor.getLastTotpStep());
        if (matchedStep.isEmpty()) {
            recordFailure(userId);
            throw ApiException.badRequest("INVALID_TOTP_CODE", "Mã TOTP 6 chữ số không đúng");
        }
        clearFailures(userId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        doctor.setTotpSecret(doctor.getTotpPendingSecret());
        doctor.setTotpPendingSecret(null);
        doctor.setTotpEnabled(true);
        if (doctor.getConfidentialityAcceptedAt() == null) {
            doctor.setConfidentialityAcceptedAt(now);
        }
        doctor.setLastTotpStep(matchedStep.getAsLong());
        audit.log(userId, "DOCTOR_2FA_SELF_ENABLED", "users", userId, null);
        return securityStatus(userId);
    }

    public void revokeMyTrustedDevices(Long userId) {
        trustedDevices.deleteByUserId(userId);
        audit.log(userId, "DOCTOR_TRUSTED_DEVICES_REVOKED", "users", userId, null);
    }

    // ---------- Tiện ích nội bộ ----------

    private User requireActiveDoctorAccount(Long userId) {
        User u = users.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Tài khoản không tồn tại"));
        if (!u.isEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Tài khoản đã bị khóa");
        }
        if (!RoleCode.DOCTOR.equals(u.getRole().getCode())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "DOCTOR_ONLY", "Chức năng này chỉ dành cho tài khoản Bác sĩ");
        }
        return u;
    }

    private String issueTrustedDevice(Long userId, String deviceLabel, OffsetDateTime now) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String rawToken = HexFormat.of().formatHex(raw);
        TrustedDevice td = new TrustedDevice();
        td.setUserId(userId);
        td.setTokenHash(sha256Hex(rawToken));
        td.setDeviceLabel(deviceLabel == null || deviceLabel.isBlank() ? "Máy tính phòng khám" : deviceLabel.trim());
        td.setExpiresAt(now.plus(TRUSTED_DEVICE_TTL));
        td.setLastUsedAt(now);
        trustedDevices.save(td);
        return rawToken;
    }

    private String ensureDoctorCode(User doctor) {
        for (DoctorLoginResolver r : doctorResolvers) {
            Optional<String> code = r.ensureDoctorProfileAndCode(doctor.getId(), doctor.getFullName(), doctor.getPhone());
            if (code.isPresent()) {
                return code.get();
            }
        }
        return null;
    }

    private String doctorCodeOf(Long userId) {
        for (DoctorLoginResolver r : doctorResolvers) {
            Optional<String> code = r.formatDoctorCode(userId);
            if (code.isPresent()) {
                return code.get();
            }
        }
        return null;
    }

    /** Mã kích hoạt dạng MS-XXXX-XXXX (TL Action Item #4: normalize bỏ gạch nối & khoảng trắng khi băm). */
    static String generateActivationCode() {
        StringBuilder sb = new StringBuilder("MS-");
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    static String normalizeActivationCode(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
    }

    static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Thiếu SHA-256", e);
        }
    }

    private void checkNotLocked(Long userId) {
        Instant now = Instant.now(clock);
        FailureWindow w = mfaFailures.get(userId);
        if (w != null) {
            if (now.isAfter(w.expiresAt())) {
                mfaFailures.remove(userId, w);
            } else if (w.count() >= MAX_MFA_FAILURES) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MFA_TOO_MANY_ATTEMPTS",
                        "Tài khoản đang tạm khóa xác thực 2FA 5 phút do nhập sai quá 5 lần.");
            }
        }
    }

    private int recordFailure(Long userId) {
        Instant now = Instant.now(clock);
        return mfaFailures.compute(userId, (k, prev) -> {
            if (prev == null || now.isAfter(prev.expiresAt())) {
                return new FailureWindow(1, now.plus(LOCKOUT_WINDOW));
            }
            return new FailureWindow(prev.count() + 1, prev.expiresAt());
        }).count();
    }

    private void clearFailures(Long userId) {
        mfaFailures.remove(userId);
    }
}
