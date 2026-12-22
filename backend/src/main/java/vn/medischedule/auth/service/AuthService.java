package vn.medischedule.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.domain.Role;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.dto.AuthDtos.DoctorAccount;
import vn.medischedule.auth.dto.AuthDtos.LoginRequest;
import vn.medischedule.auth.dto.AuthDtos.RegisterRequest;
import vn.medischedule.auth.dto.AuthDtos.StaffAccount;
import vn.medischedule.auth.dto.AuthDtos.TokenResponse;
import vn.medischedule.auth.dto.AuthDtos.UpdateUserRequest;
import vn.medischedule.auth.dto.AuthDtos.UserBrief;
import vn.medischedule.auth.dto.AuthDtos.UserCreatedEvent;
import vn.medischedule.auth.dto.AuthDtos.UserUpdatedEvent;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.auth.repository.RoleRepository;
import vn.medischedule.auth.repository.UserRepository;
import vn.medischedule.auth.security.JwtService;
import vn.medischedule.common.exception.ApiException;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class AuthService {

    public static final String INTERNAL_PATIENT_EMAIL_SUFFIX = "@patient.medischedule.local";

    /** Trả về null nếu là email kỹ thuật nội bộ (@patient.medischedule.local) để không hiển thị ra giao diện nghiệp vụ. */
    public static String publicEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String trimmed = email.trim();
        return isInternalPatientEmail(trimmed) ? null : trimmed;
    }

    public static boolean isInternalPatientEmail(String email) {
        return email != null && email.trim().toLowerCase().endsWith(INTERNAL_PATIENT_EMAIL_SUFFIX);
    }

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final ApplicationEventPublisher events;
    private List<DoctorLoginResolver> doctorResolvers = List.of();
    private DoctorAuthService doctorAuth;

    @Autowired
    public AuthService(UserRepository users, RoleRepository roles, PasswordEncoder encoder, JwtService jwt,
                       ApplicationEventPublisher events) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.jwt = jwt;
        this.events = events;
    }

    @Autowired(required = false)
    void setDoctorResolvers(List<DoctorLoginResolver> doctorResolvers) {
        this.doctorResolvers = doctorResolvers == null ? List.of() : doctorResolvers;
    }

    @Autowired(required = false)
    void setDoctorAuth(@org.springframework.context.annotation.Lazy DoctorAuthService doctorAuth) {
        this.doctorAuth = doctorAuth;
    }

    /** Tìm tài khoản theo email, SĐT, tên đăng nhập hoặc Mã bác sĩ / số chứng chỉ hành nghề. */
    @Transactional(readOnly = true)
    public Optional<User> findByLoginToken(String rawLogin) {
        if (rawLogin == null || rawLogin.isBlank()) {
            return Optional.empty();
        }
        String login = rawLogin.trim();
        Optional<User> found;
        if (login.contains("@")) {
            found = users.findByEmailIgnoreCase(login);
        } else if (login.matches("\\+?\\d+")) {
            // Tên đăng nhập cũng có thể toàn số: không khớp SĐT thì thử tiếp tên đăng nhập
            found = users.findByPhone(login).or(() -> users.findByUsernameIgnoreCase(login));
        } else {
            found = users.findByUsernameIgnoreCase(login);
        }
        if (found.isPresent()) {
            return found;
        }
        for (DoctorLoginResolver resolver : doctorResolvers) {
            Optional<User> resolved = resolver.resolveDoctorUserId(login)
                    .flatMap(users::findById)
                    .filter(u -> RoleCode.DOCTOR.equals(u.getRole().getCode()));
            if (resolved.isPresent()) {
                return resolved;
            }
        }
        return Optional.empty();
    }

    /** Đăng nhập bằng email, số điện thoại, tên đăng nhập hoặc Mã bác sĩ (hỗ trợ 2FA TOTP & kích hoạt lần đầu D0-A/D0-B). */
    @Transactional
    public TokenResponse login(LoginRequest req) {
        User user = findByLoginToken(req.login())
                .filter(u -> u.getPasswordHash() != null && encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> ApiException.unauthorized("BAD_CREDENTIALS", "Tài khoản hoặc mật khẩu không đúng"));
        if (!user.isEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Tài khoản đã bị khóa");
        }
        if (doctorAuth != null && RoleCode.DOCTOR.equals(user.getRole().getCode())) {
            Optional<TokenResponse> doctorFlow = doctorAuth.interceptDoctorLogin(user, req);
            if (doctorFlow.isPresent()) {
                return doctorFlow.get();
            }
        }
        user.setLastLoginAt(OffsetDateTime.now());
        return token(user);
    }

    /** Tài khoản vai trò DOCTOR chưa bị khóa. */
    @Transactional(readOnly = true)
    public List<DoctorAccount> activeDoctors() {
        return users.findByRole_CodeAndEnabledTrue(RoleCode.DOCTOR).stream()
                .map(u -> new DoctorAccount(u.getId(), u.getFullName()))
                .toList();
    }

    /** Danh sách userId tài khoản đang hoạt động theo vai trò (dùng gửi thông báo nội bộ theo vai trò). */
    @Transactional(readOnly = true)
    public List<Long> activeUserIdsByRole(String roleCode) {
        return users.findByRole_CodeAndEnabledTrue(roleCode).stream()
                .map(User::getId)
                .toList();
    }

    /** Mọi tài khoản nhân viên (trừ bệnh nhân), kể cả đã khóa, để hiện tên trên lịch cũ. */
    @Transactional(readOnly = true)
    public List<StaffAccount> staffAccounts() {
        return users.findByRole_CodeNot(RoleCode.PATIENT).stream()
                .map(u -> new StaffAccount(u.getId(), u.getFullName(), u.getRole().getCode(), u.isEnabled()))
                .toList();
    }

    @Transactional
    public TokenResponse register(RegisterRequest req) {
        User user = createUser(req.email(), null, req.password(), req.fullName(), req.phone(), RoleCode.PATIENT);
        return token(user);
    }

    /** Dùng chung cho đăng ký bệnh nhân, admin tạo nhân viên và khởi tạo admin. */
    @Transactional
    public User createUser(String email, String username, String rawPassword, String fullName, String phone, String roleCode) {
        String normalized = email.trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(normalized)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS", "Email đã được sử dụng");
        }
        String uname = username == null || username.isBlank() ? null : username.trim().toLowerCase();
        if (uname != null && users.existsByUsernameIgnoreCase(uname)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_EXISTS", "Tên đăng nhập đã được sử dụng");
        }
        String ph = phone == null || phone.isBlank() ? null : phone.trim();
        if (ph != null && users.existsByPhone(ph)) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS", "Số điện thoại đã được sử dụng");
        }
        User u = new User();
        u.setEmail(normalized);
        u.setUsername(uname);
        u.setPasswordHash(encoder.encode(rawPassword));
        u.setFullName(fullName.trim());
        u.setPhone(ph);
        u.setRole(role(roleCode));
        User saved = users.save(u);
        events.publishEvent(new UserCreatedEvent(saved.getId(), saved.getFullName(), saved.getPhone(), roleCode));
        return saved;
    }

    /**
     * Lễ tân cấp tài khoản bệnh nhân bằng SĐT cho một hồ sơ đã tồn tại.
     * Tự sinh email nội bộ để thỏa ràng buộc users.email NOT NULL UNIQUE và không phát UserCreatedEvent
     * để tránh listener tạo thêm hồ sơ bệnh nhân trùng lặp.
     */
    @Transactional
    public User createPatientAccountByPhone(String rawPassword, String fullName, String phone) {
        String ph = phone == null ? "" : phone.trim();
        if (ph.isEmpty()) {
            throw ApiException.badRequest("PHONE_REQUIRED", "Hồ sơ chưa có số điện thoại để tạo tài khoản");
        }
        if (users.existsByPhone(ph)) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS", "Số điện thoại đã được sử dụng cho tài khoản khác");
        }
        String email = nextInternalPatientEmail(ph, null);
        User u = new User();
        u.setEmail(email);
        u.setUsername(null);
        u.setPasswordHash(encoder.encode(rawPassword));
        u.setFullName(fullName.trim());
        u.setPhone(ph);
        u.setRole(role(RoleCode.PATIENT));
        return saveUser(u);
    }

    /**
     * Lễ tân cấp lại mật khẩu tạm cho tài khoản bệnh nhân tại quầy (chỉ cho phép vai trò PATIENT).
     */
    @Transactional
    public User resetPatientPassword(Long userId, String rawPassword) {
        User u = find(userId);
        if (!RoleCode.PATIENT.equals(u.getRole().getCode())) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_NOT_PATIENT",
                    "Chỉ được cấp lại mật khẩu tại quầy cho tài khoản bệnh nhân");
        }
        u.setPasswordHash(encoder.encode(rawPassword));
        return saveUser(u);
    }

    /** Map SĐT -> userId của các tài khoản đang giữ SĐT đó (một truy vấn batch, phục vụ nhận diện SĐT dùng chung). */
    @Transactional(readOnly = true)
    public Map<String, Long> phoneOwners(Collection<String> phones) {
        if (phones == null || phones.isEmpty()) {
            return Map.of();
        }
        List<String> normalized = phones.stream()
                .filter(p -> p != null && !p.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            return Map.of();
        }
        return users.findByPhoneIn(normalized).stream()
                .filter(u -> u.getPhone() != null)
                .collect(Collectors.toMap(User::getPhone, User::getId, (a, b) -> a));
    }

    /** Tài khoản theo id, cho module khác đọc. */
    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return UserResponse.of(find(id));
    }

    /** Thông tin rút gọn theo id (bỏ qua id không tồn tại), một truy vấn cho cả danh sách. */
    @Transactional(readOnly = true)
    public Map<Long, UserBrief> briefs(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return users.findAllById(ids).stream()
                .map(u -> new UserBrief(u.getId(), u.getFullName(), u.getPhone(), u.getEmail()))
                .collect(Collectors.toMap(UserBrief::id, Function.identity()));
    }

    /** Admin sửa họ tên, email, tên đăng nhập (chỉ nhân viên), SĐT (bắt buộc với bệnh nhân vì dùng đăng nhập). */
    @Transactional
    public User updateUser(Long id, UpdateUserRequest req) {
        User u = find(id);
        boolean patient = RoleCode.PATIENT.equals(u.getRole().getCode());
        String email = req.email().trim().toLowerCase();
        if (!email.equalsIgnoreCase(u.getEmail()) && users.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS", "Email đã được sử dụng");
        }
        String uname = patient ? u.getUsername()
                : req.username() == null || req.username().isBlank() ? null : req.username().trim().toLowerCase();
        if (uname != null && !uname.equalsIgnoreCase(u.getUsername()) && users.existsByUsernameIgnoreCase(uname)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_EXISTS", "Tên đăng nhập đã được sử dụng");
        }
        String ph = req.phone() == null || req.phone().isBlank() ? null : req.phone().trim();
        if (patient && ph == null) {
            throw ApiException.badRequest("PHONE_REQUIRED", "Bệnh nhân cần số điện thoại để đăng nhập");
        }
        if (ph != null && !ph.equals(u.getPhone()) && users.existsByPhone(ph)) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS", "Số điện thoại đã được sử dụng");
        }
        u.setEmail(email);
        u.setUsername(uname);
        u.setFullName(req.fullName().trim());
        u.setPhone(ph);
        events.publishEvent(new UserUpdatedEvent(u.getId(), u.getFullName(), ph));
        return u;
    }

    /**
     * Đồng bộ họ tên + SĐT đăng nhập của tài khoản bệnh nhân khi bệnh nhân tự sửa hồ sơ hoặc Lễ tân/Admin sửa hồ sơ.
     * Chạy trong transaction của bên gọi: SĐT đã thuộc tài khoản khác → 409 PHONE_EXISTS và bên gọi rollback toàn bộ.
     */
    @Transactional
    public void updateContact(Long id, String fullName, String phone) {
        User u = find(id);
        String ph = phone.trim();
        boolean phoneChanged = !ph.equals(u.getPhone());
        if (phoneChanged && users.existsByPhone(ph)) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS", "Số điện thoại đã được tài khoản khác sử dụng");
        }
        if (phoneChanged && isInternalPatientEmail(u.getEmail())) {
            u.setEmail(nextInternalPatientEmail(ph, u.getId()));
        }
        u.setFullName(fullName.trim());
        u.setPhone(ph);
        saveUser(u);
        events.publishEvent(new UserUpdatedEvent(u.getId(), u.getFullName(), ph));
    }

    private String nextInternalPatientEmail(String phone, Long currentUserId) {
        String candidate = phone + INTERNAL_PATIENT_EMAIL_SUFFIX;
        Optional<User> existing = users.findByEmailIgnoreCase(candidate);
        if (existing.isEmpty() || (currentUserId != null && currentUserId.equals(existing.get().getId()))) {
            return candidate;
        }
        return phone + "." + System.currentTimeMillis() + INTERNAL_PATIENT_EMAIL_SUFFIX;
    }

    /** Flush ngay trong transaction để bắt vi phạm unique index (uq_users_phone, users_email_key) khi ghi đồng thời. */
    private User saveUser(User u) {
        try {
            return users.saveAndFlush(u);
        } catch (DataIntegrityViolationException e) {
            String msg = String.valueOf(e.getMostSpecificCause().getMessage()).toLowerCase();
            if (msg.contains("uq_users_phone") || msg.contains("phone")) {
                throw new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS",
                        "Số điện thoại đã được sử dụng cho tài khoản khác");
            }
            if (msg.contains("users_email_key") || msg.contains("email")) {
                throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS", "Email đã được sử dụng");
            }
            throw e;
        }
    }

    private User find(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Tài khoản không tồn tại"));
    }

    public Role role(String code) {
        return roles.findByCode(code)
                .orElseThrow(() -> ApiException.badRequest("ROLE_NOT_FOUND", "Vai trò không tồn tại: " + code));
    }

    public String encode(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    private TokenResponse token(User u) {
        return new TokenResponse(jwt.issue(u), "Bearer", jwt.ttlSeconds(), UserResponse.of(u));
    }
}
