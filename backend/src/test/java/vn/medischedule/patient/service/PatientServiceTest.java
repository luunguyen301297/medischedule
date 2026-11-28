package vn.medischedule.patient.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.domain.Patient;
import vn.medischedule.patient.dto.PatientDtos.ReceptionPatientRequest;
import vn.medischedule.patient.repository.PatientRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit test (không Spring, không DB): lễ tân đặt hộ dùng lại hồ sơ trùng SĐT + họ tên. */
class PatientServiceTest {

    static final String PHONE = "0912000111";

    PatientRepository repo = mock(PatientRepository.class);
    PatientService service = new PatientService(repo);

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
        existing.setRelation(Patient.Relation.CHILD);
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

        // BHYT không bắt buộc mức hưởng, lưu dị ứng + giữ nguyên ownerUserId và relation
        var saved = service.updateAtReception(7L,
                new ReceptionPatientRequest("Nguyễn Văn A", LocalDate.of(2015, 5, 1), "Nam", "012345678901", PHONE,
                        "Cầu Giấy", "dn4010123456789", LocalDate.of(2027, 12, 31), null, "Đậu phộng"));
        assertThat(saved.bhytNumber()).isEqualTo("DN4010123456789");
        assertThat(saved.bhytRate()).isNull();
        assertThat(saved.allergyNote()).isEqualTo("Đậu phộng");
        assertThat(existing.getOwnerUserId()).isEqualTo(42L);
        assertThat(existing.getRelation()).isEqualTo(Patient.Relation.CHILD);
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
                && p.getOwnerUserId() == null && p.getRelation() == Patient.Relation.SELF));
    }

    @Test
    void selfProfileIsReusedOrCreatedForAccount() {
        Patient child = patient(3L, "Bé C");
        child.setRelation(Patient.Relation.CHILD);
        Patient self = patient(4L, "Nguyễn Văn A");
        self.setRelation(Patient.Relation.SELF);
        when(repo.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(20L)).thenReturn(List.of(child, self));
        assertThat(service.findOrCreateSelf(20L, "Nguyễn Văn A", PHONE).id()).isEqualTo(4L);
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
                && p.getSource() == Patient.Source.APP && p.getRelation() == Patient.Relation.SELF));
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
