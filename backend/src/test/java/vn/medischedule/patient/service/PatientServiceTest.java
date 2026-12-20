package vn.medischedule.patient.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.dto.AuthDtos.UserBrief;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.domain.Patient;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.dto.PatientDtos.PatientRequest;
import vn.medischedule.patient.dto.PatientDtos.ReceptionPatientRequest;
import vn.medischedule.patient.dto.PatientDtos.SelfPatientRequest;
import vn.medischedule.patient.repository.PatientRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Unit test (không Spring, không DB): lễ tân đặt hộ dùng lại hồ sơ trùng SĐT + họ tên. */
class PatientServiceTest {

    static final String PHONE = "0912000111";

    PatientRepository repo = mock(PatientRepository.class);
    AuthService auth = mock(AuthService.class);
    PatientService service = new PatientService(repo, auth);

    @Test
    void sameNameIgnoringCaseAndSpacesReusesProfile() {
        when(repo.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(PHONE))
                .thenReturn(List.of(patient(5L, "Trần Thị B"), patient(7L, "Nguyễn Văn A")));

        var res = service.findOrCreateAtReception("  nguyễn   văn a ", PHONE, null, null);

        assertThat(res.id()).isEqualTo(7L);
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void differentNameCreatesNewProfile() {
        when(repo.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(PHONE)).thenReturn(List.of(patient(5L, "Trần Thị B")));
        when(repo.saveAndFlush(any())).thenAnswer(i -> {
            Patient p = i.getArgument(0);
            if (p.getId() == null) p.setId(9L);
            return p;
        });

        var res = service.findOrCreateAtReception("Trần Thị C", PHONE, null, null);

        assertThat(res.id()).isEqualTo(9L);
        assertThat(res.patientCode()).isEqualTo("BN000009");
        assertThat(res.fullName()).isEqualTo("Trần Thị C");
    }

    @Test
    void receptionUpdatePreservesOwnerAndValidatesNationalIdAndBhyt() {
        Patient existing = patient(7L, "Nguyễn Văn A");
        existing.setOwnerUserId(42L);
        when(repo.findById(7L)).thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        // CCCD trùng hồ sơ khác → chặn trước khi flush (TL Action Item #4)
        when(repo.existsByNationalIdAndIdNot("012345678901", 7L)).thenReturn(true);
        assertThatThrownBy(() -> service.updateAtReception(7L,
                new ReceptionPatientRequest("Nguyễn Văn A", null, "Nam", "012345678901", PHONE, null, null, null, null, null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("NATIONAL_ID_EXISTS");
        verify(repo, never()).saveAndFlush(any());

        when(repo.existsByNationalIdAndIdNot("012345678901", 7L)).thenReturn(false);
        // Mức hưởng BHYT sai → BHYT_RATE_INVALID
        assertThatThrownBy(() -> service.updateAtReception(7L,
                new ReceptionPatientRequest("Nguyễn Văn A", null, "Nam", "012345678901", PHONE, null, "DN4010123456789", null, (short) 70, null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("BHYT_RATE_INVALID");

        // BHYT không bắt buộc mức hưởng, lưu dị ứng + giữ nguyên ownerUserId
        var saved = service.updateAtReception(7L,
                new ReceptionPatientRequest("Nguyễn Văn A", LocalDate.of(2015, 5, 1), "Nam", "012345678901", PHONE,
                        "Cầu Giấy", "dn4010123456789", LocalDate.of(2027, 12, 31), null, "Đậu phộng"));
        assertThat(saved.bhytNumber()).isEqualTo("DN4010123456789");
        assertThat(saved.bhytRate()).isNull();
        assertThat(saved.allergyNote()).isEqualTo("Đậu phộng");
        assertThat(existing.getOwnerUserId()).isEqualTo(42L);
    }

    @Test
    void guestBookingReusesSameNameOrCreatesGuestSourceProfile() {
        when(repo.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(PHONE)).thenReturn(List.of(patient(7L, "Nguyễn Văn A")));
        assertThat(service.findOrCreateGuest("nguyễn văn  a", PHONE).id()).isEqualTo(7L);
        verify(repo, never()).saveAndFlush(any());

        when(repo.saveAndFlush(any())).thenAnswer(i -> {
            Patient p = i.getArgument(0);
            if (p.getId() == null) p.setId(9L);
            return p;
        });
        var res = service.findOrCreateGuest("Lê Văn D", PHONE);

        assertThat(res.id()).isEqualTo(9L);
        verify(repo, atLeastOnce()).saveAndFlush(argThat(p -> p.getSource() == Patient.Source.GUEST
                && p.getOwnerUserId() == null));
    }

    @Test
    void accountProfileIsReusedOrCreatedForAccount() {
        // Mỗi tài khoản một hồ sơ: dùng lại hồ sơ đó dù họ tên tài khoản đã đổi
        Patient own = patient(4L, "Nguyễn Văn A");
        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(20L)).thenReturn(List.of(own));
        assertThat(service.findOrCreateSelf(20L, "Nguyễn Văn An", PHONE).id()).isEqualTo(4L);
        verify(repo, never()).saveAndFlush(any());

        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(21L)).thenReturn(List.of());
        when(repo.saveAndFlush(any())).thenAnswer(i -> {
            Patient p = i.getArgument(0);
            if (p.getId() == null) p.setId(11L);
            return p;
        });
        var res = service.findOrCreateSelf(21L, " Trần B ", PHONE);

        assertThat(res.id()).isEqualTo(11L);
        assertThat(res.fullName()).isEqualTo("Trần B");
        verify(repo, atLeastOnce()).saveAndFlush(argThat(p -> p.getOwnerUserId() == 21L
                && p.getSource() == Patient.Source.APP));
    }

    // ---------- remove-patient-relatives ----------

    @Test
    void ownedByReturnsSingleProfileOrEmpty() {
        Patient own = patient(4L, "Nguyễn Văn A");
        own.setOwnerUserId(20L);
        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(20L)).thenReturn(List.of(own));
        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(21L)).thenReturn(List.of());

        assertThat(service.ownedBy(20L)).map(PatientProfile::id).contains(4L);
        assertThat(service.ownedBy(21L)).isEmpty();
        assertThat(service.byOwner(20L)).extracting(PatientProfile::id).containsExactly(4L);
        assertThat(service.byOwner(21L)).isEmpty();
    }

    @Test
    void adminCreatingSecondProfileForAccountIsProfileExists() {
        // Index unique uq_patient_owner chặn ở DB → 409 PROFILE_EXISTS
        when(repo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup",
                new RuntimeException("duplicate key value violates unique constraint \"uq_patient_owner\"")));

        assertThatThrownBy(() -> service.create(new PatientRequest(20L, "Trần B", null, null, null, PHONE, null, null,
                null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .extracting("code", "status")
                .containsExactly("PROFILE_EXISTS", HttpStatus.CONFLICT);
    }

    @Test
    void checkInProfileReusesSamePhoneAndNameAndUpdatesIt() {
        Patient existing = patient(7L, "Nguyễn Văn A");
        when(repo.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(PHONE)).thenReturn(List.of(existing));
        when(repo.findById(7L)).thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        var res = service.findOrCreateFromReception(new ReceptionPatientRequest(" nguyễn  văn a ", LocalDate.of(2015, 5, 1),
                "Nam", null, PHONE, "Cầu Giấy", null, null, null, "Tôm"));

        assertThat(res.id()).isEqualTo(7L);
        assertThat(existing.getAllergyNote()).isEqualTo("Tôm");
        assertThat(existing.getDateOfBirth()).isEqualTo(LocalDate.of(2015, 5, 1));
        verify(repo, never()).existsByNationalId(any());
    }

    @Test
    void checkInProfileCreatesNewWhenNoSamePhoneAndName() {
        when(repo.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(PHONE)).thenReturn(List.of(patient(5L, "Trần Thị B")));
        when(repo.saveAndFlush(any())).thenAnswer(i -> {
            Patient p = i.getArgument(0);
            if (p.getId() == null) p.setId(12L);
            return p;
        });

        var res = service.findOrCreateFromReception(new ReceptionPatientRequest("Lê Văn C", null, null, null, PHONE,
                null, null, null, null, null));

        assertThat(res.id()).isEqualTo(12L);
        assertThat(res.patientCode()).isEqualTo("BN000012");
        verify(repo, atLeastOnce()).saveAndFlush(argThat(p -> p.getSource() == Patient.Source.RECEPTION
                && p.getOwnerUserId() == null && "Lê Văn C".equals(p.getFullName())));
    }

    // ---------- Bệnh nhân tự cập nhật hồ sơ (patient-medical-profile) ----------

    static final long OWNER = 42L;

    private Patient ownedWithBhyt() {
        Patient p = patient(7L, "Nguyễn Văn A");
        p.setOwnerUserId(OWNER);
        p.setBhytNumber("DN4010123456789");
        p.setBhytRate((short) 80);
        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(OWNER)).thenReturn(List.of(p));
        when(repo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        return p;
    }

    private static SelfPatientRequest self(String phone, String nationalId, String bhyt) {
        return new SelfPatientRequest(" Nguyễn Văn An ", LocalDate.of(1990, 1, 2), "Nam", nationalId, phone,
                "Hà Nội", bhyt, LocalDate.of(2030, 12, 31), "Penicillin");
    }

    @Test
    void selfUpdateSameBhytKeepsRateAndSyncsAccount() {
        Patient p = ownedWithBhyt();

        PatientProfile res = service.updateMine(OWNER, self("0912000222", null, "dn4010123456789"));

        assertThat(res.fullName()).isEqualTo("Nguyễn Văn An");
        assertThat(res.phone()).isEqualTo("0912000222");
        assertThat(res.bhytNumber()).isEqualTo("DN4010123456789");
        assertThat(res.bhytRate()).isEqualTo((short) 80);
        assertThat(res.allergyNote()).isEqualTo("Penicillin");
        assertThat(p.getOwnerUserId()).isEqualTo(OWNER);
        verify(auth).updateContact(OWNER, " Nguyễn Văn An ", "0912000222");
    }

    @Test
    void selfUpdateNewBhytClearsRateForReceptionToConfirm() {
        ownedWithBhyt();

        assertThat(service.updateMine(OWNER, self(PHONE, null, "HS4010000000001")).bhytRate()).isNull();
    }

    @Test
    void selfUpdateRemovingBhytClearsRate() {
        ownedWithBhyt();

        PatientProfile res = service.updateMine(OWNER, self(PHONE, null, ""));

        assertThat(res.bhytNumber()).isNull();
        assertThat(res.bhytRate()).isNull();
    }

    @Test
    void selfUpdateDuplicateNationalIdIsRejectedBeforeTouchingAccount() {
        ownedWithBhyt();
        when(repo.existsByNationalIdAndIdNot("012345678901", 7L)).thenReturn(true);

        assertThatThrownBy(() -> service.updateMine(OWNER, self(PHONE, "012345678901", null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("NATIONAL_ID_EXISTS");
        verifyNoInteractions(auth);
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void selfUpdatePhoneTakenByOtherAccountSavesNothing() {
        ownedWithBhyt();
        doThrow(new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS", "x"))
                .when(auth).updateContact(eq(OWNER), anyString(), eq("0912999999"));

        assertThatThrownBy(() -> service.updateMine(OWNER, self("0912999999", null, null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("PHONE_EXISTS");
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void selfUpdateWithoutProfileIs404() {
        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(99L)).thenReturn(List.of());

        assertThatThrownBy(() -> service.updateMine(99L, self(PHONE, null, null)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("PATIENT_NOT_FOUND");
    }

    @Test
    void searchForReceptionTrimsAndEscapesWildcardsAndClampsPaging() {
        Patient p = patient(7L, "Nguyễn Văn A");
        when(repo.searchForReception("nguyễn_100%\\x", "%nguyễn\\_100\\%\\\\x%", 100, 0L))
                .thenReturn(List.of(p));
        when(repo.countForReception("nguyễn_100%\\x", "%nguyễn\\_100\\%\\\\x%")).thenReturn(1L);

        Page<PatientLite> res = service.searchForReception("  nguyễn_100%\\x ", -2, 500);

        assertThat(res.getTotalElements()).isEqualTo(1);
        assertThat(res.getContent()).extracting(PatientLite::id).containsExactly(7L);
    }

    @Test
    void searchForReceptionHandlesNullQuery() {
        when(repo.searchForReception("", "%%", 1, 1L)).thenReturn(List.of());
        when(repo.countForReception("", "%%")).thenReturn(0L);

        Page<PatientLite> res = service.searchForReception(null, 1, 0);

        assertThat(res.getTotalElements()).isZero();
        verify(repo).searchForReception("", "%%", 1, 1L);
    }

    @Test
    void createAccountForPatientGeneratesSixCharPasswordAndLinksOwner() {
        Patient p = patient(12L, "Lê Thị E");
        when(repo.findById(12L)).thenReturn(Optional.of(p));
        when(repo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        User created = new User();
        created.setId(99L);
        when(auth.createPatientAccountByPhone(anyString(), eq("Lê Thị E"), eq(PHONE))).thenReturn(created);

        var res = service.createAccountForPatient(12L);

        assertThat(res.patientId()).isEqualTo(12L);
        assertThat(res.patientCode()).isEqualTo("BN000012");
        assertThat(res.userId()).isEqualTo(99L);
        assertThat(res.phone()).isEqualTo(PHONE);
        assertThat(res.temporaryPassword()).hasSize(6);
        assertThat(p.getOwnerUserId()).isEqualTo(99L);
        verify(auth).createPatientAccountByPhone(eq(res.temporaryPassword()), eq("Lê Thị E"), eq(PHONE));
    }

    @Test
    void createAccountForPatientRejectsWhenAlreadyLinked() {
        Patient p = patient(12L, "Lê Thị E");
        p.setOwnerUserId(55L);
        when(repo.findById(12L)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.createAccountForPatient(12L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PATIENT_ALREADY_HAS_ACCOUNT");
        verify(auth, never()).createPatientAccountByPhone(anyString(), anyString(), anyString());
    }

    @Test
    void createAccountForPatientRejectsWhenPhoneMissing() {
        Patient p = patient(12L, "Lê Thị E");
        p.setPhone("   ");
        when(repo.findById(12L)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.createAccountForPatient(12L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PHONE_REQUIRED");
        verify(auth, never()).createPatientAccountByPhone(anyString(), anyString(), anyString());
    }

    @Test
    void createAccountForPatientRejectsInvalidPhoneFormat() {
        Patient p = patient(12L, "Lê Thị E");
        p.setPhone("84912345678");
        when(repo.findById(12L)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.createAccountForPatient(12L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PHONE_INVALID");
        verify(auth, never()).createPatientAccountByPhone(anyString(), anyString(), anyString());
    }

    @Test
    void updateAtReceptionSyncsOwnerContactAndAbortsOnPhoneConflict() {
        Patient existing = patient(7L, "Nguyễn Văn A");
        existing.setOwnerUserId(42L);
        when(repo.findById(7L)).thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        service.updateAtReception(7L,
                new ReceptionPatientRequest("Nguyễn Văn An", null, "Nam", null, "0988777666", null, null, null, null, null));
        verify(auth).updateContact(42L, "Nguyễn Văn An", "0988777666");
        assertThat(existing.getPhone()).isEqualTo("0988777666");

        doThrow(new ApiException(HttpStatus.CONFLICT, "PHONE_EXISTS", "Trùng SĐT"))
                .when(auth).updateContact(42L, "Nguyễn Văn An", "0977111222");
        assertThatThrownBy(() -> service.updateAtReception(7L,
                new ReceptionPatientRequest("Nguyễn Văn An", null, "Nam", null, "0977111222", null, null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PHONE_EXISTS");
        assertThat(existing.getPhone()).isEqualTo("0988777666");
    }

    @Test
    void searchForReceptionHidesInternalEmailAndFlagsSharedPhone() {
        Patient linkedInternal = patient(1L, "Nguyễn A");
        linkedInternal.setOwnerUserId(10L);
        linkedInternal.setPhone("0911111111");

        Patient linkedReal = patient(2L, "Nguyễn B");
        linkedReal.setOwnerUserId(11L);
        linkedReal.setPhone("0922222222");

        Patient familyShared = patient(3L, "Bé Con A");
        familyShared.setPhone("0911111111");

        when(repo.searchForReception("", "%%", 20, 0L)).thenReturn(List.of(linkedInternal, linkedReal, familyShared));
        when(repo.countForReception("", "%%")).thenReturn(3L);
        when(auth.briefs(List.of(10L, 11L))).thenReturn(Map.of(
                10L, new UserBrief(10L, "Nguyễn A", "0911111111", "0911111111@patient.medischedule.local"),
                11L, new UserBrief(11L, "Nguyễn B", "0922222222", "real@example.com")
        ));
        when(auth.phoneOwners(List.of("0911111111"))).thenReturn(Map.of("0911111111", 10L));

        Page<PatientLite> page = service.searchForReception("", 0, 20);

        assertThat(page.getContent().get(0).accountEmail()).isNull();
        assertThat(page.getContent().get(0).phoneUsedByOtherAccount()).isFalse();
        assertThat(page.getContent().get(1).accountEmail()).isEqualTo("real@example.com");
        assertThat(page.getContent().get(2).phoneUsedByOtherAccount()).isTrue();
    }

    @Test
    void resetPasswordForPatientGeneratesNewSixCharPasswordAndRejectsUnlinked() {
        Patient unlinked = patient(15L, "Trần G");
        when(repo.findById(15L)).thenReturn(Optional.of(unlinked));
        assertThatThrownBy(() -> service.resetPasswordForPatient(15L))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PATIENT_HAS_NO_ACCOUNT");

        Patient linked = patient(16L, "Trần H");
        linked.setOwnerUserId(88L);
        when(repo.findById(16L)).thenReturn(Optional.of(linked));
        User updatedUser = new User();
        updatedUser.setId(88L);
        updatedUser.setPhone(PHONE);
        when(auth.resetPatientPassword(eq(88L), anyString())).thenReturn(updatedUser);

        var res = service.resetPasswordForPatient(16L);
        assertThat(res.userId()).isEqualTo(88L);
        assertThat(res.temporaryPassword()).hasSize(6);
        verify(auth).resetPatientPassword(88L, res.temporaryPassword());
    }

    private static Patient patient(Long id, String name) {
        Patient p = new Patient();
        p.setId(id);
        p.setFullName(name);
        p.setPhone(PHONE);
        p.setPatientCode("BN%06d".formatted(id));
        return p;
    }
}
