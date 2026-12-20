package vn.medischedule.auth.service;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import vn.medischedule.auth.domain.Role;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.dto.AuthDtos.LoginRequest;
import vn.medischedule.auth.repository.RoleRepository;
import vn.medischedule.auth.repository.UserRepository;
import vn.medischedule.auth.security.JwtService;
import vn.medischedule.common.exception.ApiException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Unit test (không Spring, không DB): tra tài khoản khi đăng nhập và chặn trùng SĐT. */
class AuthServiceTest {

    UserRepository users = mock(UserRepository.class);
    RoleRepository roles = mock(RoleRepository.class);
    JwtService jwt = mock(JwtService.class);
    AuthService service = new AuthService(users, roles, NoOpPasswordEncoder.getInstance(), jwt,
            mock(ApplicationEventPublisher.class));
    User user = new User();

    @BeforeEach
    void setUp() {
        Role role = mock(Role.class);
        when(role.getCode()).thenReturn("PATIENT");
        user.setRole(role);
        user.setPasswordHash("secret123");
        user.setEnabled(true);
        when(jwt.issue(any())).thenReturn("token");
        when(users.findByPhone(any())).thenReturn(Optional.empty());
        when(users.findByUsernameIgnoreCase(any())).thenReturn(Optional.empty());
    }

    @Test
    void loginByPhone() {
        when(users.findByPhone("0912345678")).thenReturn(Optional.of(user));
        assertThat(service.login(new LoginRequest(" 0912345678 ", "secret123")).accessToken()).isEqualTo("token");
    }

    @Test
    void numericUsernameFallsBackWhenNoPhoneMatches() {
        when(users.findByUsernameIgnoreCase("12345")).thenReturn(Optional.of(user));
        assertThat(service.login(new LoginRequest("12345", "secret123")).accessToken()).isEqualTo("token");
        verify(users).findByPhone("12345");
    }

    @Test
    void wrongPasswordByPhoneIsRejected() {
        when(users.findByPhone("0912345678")).thenReturn(Optional.of(user));
        assertThatThrownBy(() -> service.login(new LoginRequest("0912345678", "wrong")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void duplicatePhoneIsRejected() {
        when(users.existsByPhone("0912345678")).thenReturn(true);
        assertThatThrownBy(() -> service.createUser("a@b.vn", null, "secret123", "A", "0912345678", "PATIENT"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Số điện thoại");
        verify(users, never()).save(any());
    }

    @Test
    void updateContactRotatesInternalPatientEmailWhenPhoneChanges() {
        user.setId(41L);
        user.setPhone("0345544845");
        user.setEmail("0345544845@patient.medischedule.local");
        when(users.findById(41L)).thenReturn(Optional.of(user));
        when(users.existsByPhone("0988123456")).thenReturn(false);
        when(users.findByEmailIgnoreCase("0988123456@patient.medischedule.local")).thenReturn(Optional.empty());
        when(users.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        service.updateContact(41L, "Đinh Văn Hải Mới", "0988123456");

        assertThat(user.getPhone()).isEqualTo("0988123456");
        assertThat(user.getFullName()).isEqualTo("Đinh Văn Hải Mới");
        assertThat(user.getEmail()).isEqualTo("0988123456@patient.medischedule.local");
    }

    @Test
    void createPatientAccountByPhoneTranslatesDbUniqueViolationToPhoneExists() {
        Role patientRole = mock(Role.class);
        when(patientRole.getCode()).thenReturn("PATIENT");
        when(roles.findByCode("PATIENT")).thenReturn(Optional.of(patientRole));
        when(users.existsByPhone("0912345678")).thenReturn(false);
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("dup", new RuntimeException("duplicate key value violates unique constraint \"uq_users_phone\"")));

        assertThatThrownBy(() -> service.createPatientAccountByPhone("Ab3kZ9", "Nguyễn Văn A", "0912345678"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PHONE_EXISTS");
    }

    @Test
    void resetPatientPasswordRejectsNonPatientRole() {
        User staff = new User();
        staff.setId(5L);
        Role recRole = mock(Role.class);
        when(recRole.getCode()).thenReturn("RECEPTIONIST");
        staff.setRole(recRole);
        when(users.findById(5L)).thenReturn(Optional.of(staff));

        assertThatThrownBy(() -> service.resetPatientPassword(5L, "Ab3kZ9"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("ACCOUNT_NOT_PATIENT");
        verify(users, never()).saveAndFlush(any());
    }
}
