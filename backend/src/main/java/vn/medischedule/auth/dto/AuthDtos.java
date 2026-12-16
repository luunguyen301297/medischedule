package vn.medischedule.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.medischedule.auth.domain.User;

import java.time.OffsetDateTime;

/** Request/response của module auth. */
public final class AuthDtos {

    private AuthDtos() {}

    /** login: email, số điện thoại, tên đăng nhập hoặc Mã bác sĩ (BSxxxx / số chứng chỉ). */
    public record LoginRequest(
            @NotBlank String login,
            @NotBlank String password,
            String trustedDeviceToken) {
        public LoginRequest(String login, String password) {
            this(login, password, null);
        }
    }

    /** Bệnh nhân tự đăng ký; luôn nhận vai trò PATIENT. SĐT bắt buộc vì dùng để đăng nhập. */
    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone) {}

    /** Admin tạo tài khoản nhân viên với vai trò chỉ định. */
    public record CreateUserRequest(
            @NotBlank @Email String email,
            @Pattern(regexp = "^[a-zA-Z0-9._-]{3,50}$", message = "Tên đăng nhập 3–50 ký tự: chữ, số, dấu chấm, gạch") String username,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 120) String fullName,
            @Size(max = 15) String phone,
            @NotBlank String role) {}

    /** Admin sửa thông tin tài khoản; username bị bỏ qua với tài khoản bệnh nhân. */
    public record UpdateUserRequest(
            @NotBlank @Email String email,
            @Pattern(regexp = "^[a-zA-Z0-9._-]{3,50}$", message = "Tên đăng nhập 3–50 ký tự: chữ, số, dấu chấm, gạch") String username,
            @NotBlank @Size(max = 120) String fullName,
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone) {}

    /** Phát khi admin sửa tài khoản, để module khác đồng bộ bản sao họ tên / SĐT (vd. clinic.staff). */
    public record UserUpdatedEvent(Long userId, String fullName, String phone) {}

    /** Phát khi tạo tài khoản (cùng transaction), để module khác khởi tạo dữ liệu đi kèm (vd. hồ sơ bệnh nhân). */
    public record UserCreatedEvent(Long userId, String fullName, String phone, String roleCode) {}

    public record ChangeRoleRequest(@NotBlank String role) {}

    public record UserResponse(Long id, String email, String username, String fullName, String phone, String role,
                               boolean enabled, OffsetDateTime lastLoginAt, OffsetDateTime createdAt,
                               boolean totpEnabled, boolean activationRequired,
                               OffsetDateTime confidentialityAcceptedAt,
                               String doctorCode, String activationCode, OffsetDateTime activationExpiresAt) {
        public UserResponse(Long id, String email, String username, String fullName, String phone, String role,
                            boolean enabled, OffsetDateTime lastLoginAt, OffsetDateTime createdAt) {
            this(id, email, username, fullName, phone, role, enabled, lastLoginAt, createdAt,
                    false, false, null, null, null, null);
        }

        public static UserResponse of(User u) {
            return new UserResponse(u.getId(), u.getEmail(), u.getUsername(), u.getFullName(), u.getPhone(),
                    u.getRole().getCode(), u.isEnabled(), u.getLastLoginAt(), u.getCreatedAt(),
                    u.isTotpEnabled(), u.isActivationRequired(), u.getConfidentialityAcceptedAt(),
                    null, null, null);
        }

        public UserResponse withActivation(String doctorCode, String activationCode, OffsetDateTime activationExpiresAt) {
            return new UserResponse(id, email, username, fullName, phone, role, enabled, lastLoginAt, createdAt,
                    totpEnabled, activationRequired, confidentialityAcceptedAt,
                    doctorCode, activationCode, activationExpiresAt);
        }
    }

    /** Tài khoản bác sĩ đang hoạt động, cho module khác (clinic) đọc qua AuthService. */
    public record DoctorAccount(Long userId, String fullName) {}

    /** Tài khoản nhân viên (mọi vai trò trừ PATIENT), kể cả đã khóa. */
    public record StaffAccount(Long userId, String fullName, String role, boolean enabled) {}

    /** Thông tin rút gọn của một tài khoản, cho module khác hiển thị tên / liên hệ (vd. support). */
    public record UserBrief(Long id, String fullName, String phone, String email) {}

    public record TokenResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            UserResponse user,
            boolean mfaRequired,
            String mfaToken,
            String trustedDeviceToken) {
        public TokenResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
            this(accessToken, tokenType, expiresIn, user, false, null, null);
        }

        public static TokenResponse mfaChallenge(String mfaToken, UserResponse user) {
            return new TokenResponse(null, "Bearer", 0, user, true, mfaToken, null);
        }
    }

    // ---------- D0-A & D0-B: Bác sĩ 2FA TOTP, Kích hoạt lần đầu, Khôi phục ----------

    /** Phản hồi khi Admin tạo tài khoản nhân sự hoặc cấp lại kích hoạt cho bác sĩ (A1b). */
    public record AdminUserActivationResponse(
            UserResponse user,
            String doctorCode,
            String activationCode,
            OffsetDateTime activationExpiresAt) {}

    public record VerifyMfaRequest(
            @NotBlank(message = "Thiếu mã phiên xác thực 2FA") String mfaToken,
            @NotBlank(message = "Nhập mã xác thực 6 chữ số")
            @Pattern(regexp = "^\\s*\\d{6}\\s*$", message = "Mã TOTP gồm đúng 6 chữ số") String totpCode,
            boolean rememberDevice,
            @Size(max = 160) String deviceLabel) {}

    public record StartDoctorActivationRequest(
            @NotBlank(message = "Nhập Mã bác sĩ, email hoặc tên đăng nhập") String login,
            @NotBlank(message = "Nhập mã kích hoạt do quản trị viên cấp") String activationCode) {}

    public record StartDoctorActivationResponse(
            String activationSessionToken,
            String fullName,
            String email,
            String username,
            String doctorCode,
            String totpSecret,
            String otpauthUri) {}

    public record CompleteDoctorActivationRequest(
            @NotBlank(message = "Phiên kích hoạt không hợp lệ") String activationSessionToken,
            @NotBlank(message = "Nhập mật khẩu mới")
            @Size(min = 8, max = 72, message = "Mật khẩu mới từ 8 đến 72 ký tự") String newPassword,
            @NotBlank(message = "Nhập mã xác thực 6 chữ số từ ứng dụng Authenticator")
            @Pattern(regexp = "^\\s*\\d{6}\\s*$", message = "Mã TOTP gồm đúng 6 chữ số") String totpCode,
            boolean acceptedConfidentiality,
            boolean rememberDevice,
            @Size(max = 160) String deviceLabel) {}

    public record DoctorRecoveryCreateRequest(
            @NotBlank(message = "Nhập Mã bác sĩ, email hoặc tên đăng nhập")
            @Size(max = 120) String login,
            @NotBlank(message = "Nhập lý do (quên mật khẩu hoặc mất thiết bị 2FA)")
            @Size(max = 500) String reason) {}

    public record DoctorRecoveryRow(
            Long id,
            Long userId,
            String fullName,
            String email,
            String username,
            String doctorCode,
            String loginInput,
            String reason,
            String status,
            String handledNote,
            OffsetDateTime handledAt,
            OffsetDateTime createdAt) {}

    public record ResolveDoctorRecoveryRequest(
            /** RESET = cấp lại mã kích hoạt & xóa 2FA cũ; DISMISS = từ chối yêu cầu. */
            @NotBlank @Pattern(regexp = "RESET|DISMISS") String action,
            @Size(max = 500) String note) {}

    public record DoctorSecurityStatusResponse(
            Long userId,
            String fullName,
            String email,
            String username,
            String doctorCode,
            boolean totpEnabled,
            OffsetDateTime confidentialityAcceptedAt,
            long trustedDeviceCount) {}

    public record DoctorTwoFactorSetupResponse(
            String totpSecret,
            String otpauthUri) {}

    public record EnableDoctorTwoFactorRequest(
            @NotBlank(message = "Nhập mật khẩu hiện tại") String currentPassword,
            @NotBlank(message = "Nhập mã xác thực 6 chữ số")
            @Pattern(regexp = "^\\s*\\d{6}\\s*$", message = "Mã TOTP gồm đúng 6 chữ số") String totpCode,
            boolean acceptedConfidentiality) {}
}
