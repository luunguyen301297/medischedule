package vn.medischedule.pharmacy.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorVisitContext;
import vn.medischedule.booking.service.DoctorQueueService;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.domain.Drug;
import vn.medischedule.pharmacy.domain.Prescription;
import vn.medischedule.pharmacy.domain.PrescriptionItem;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SavePrescriptionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SignPrescriptionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SubstituteDecisionRequest;
import vn.medischedule.pharmacy.repository.DrugRepository;
import vn.medischedule.pharmacy.repository.PrescriptionItemRepository;
import vn.medischedule.pharmacy.repository.PrescriptionRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DoctorPrescriptionServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Clock FIXED_CLOCK = Clock.fixed(TODAY.atTime(9, 30).atZone(ZONE).toInstant(), ZONE);

    private PrescriptionRepository prescriptions;
    private PrescriptionItemRepository items;
    private DrugRepository drugs;
    private DoctorQueueService visits;
    private PatientService patients;
    private ClinicCatalogService catalog;
    private PharmacyService pharmacy;
    private AuthService auth;
    private DoctorPrescriptionService service;

    @BeforeEach
    void setUp() {
        prescriptions = mock(PrescriptionRepository.class);
        items = mock(PrescriptionItemRepository.class);
        drugs = mock(DrugRepository.class);
        visits = mock(DoctorQueueService.class);
        patients = mock(PatientService.class);
        catalog = mock(ClinicCatalogService.class);
        pharmacy = mock(PharmacyService.class);
        auth = mock(AuthService.class);
        service = new DoctorPrescriptionService(prescriptions, items, drugs, visits, patients, catalog, pharmacy, auth);
        service.clock = FIXED_CLOCK;

        when(catalog.requireDoctorStaff(10L)).thenReturn(
                new DoctorStaffInfo(100L, 10L, "BS. An", 1L, "Nội tổng quát", "ThS", "CCHN-01"));
    }

    @Test
    void checkSafety_detectsVietnameseAccentInsensitiveAllergyAndIgnoresShortTwoCharNames() {
        Drug d1 = drug(1L, "Hapacol 500", "Paracetamol");
        Drug d2 = drug(2L, "Efferalgan 500", "Paracetamol");
        Drug shortName = drug(3L, "B6", "Pyridoxin");
        PrescriptionItem i1 = item(1L, d1);
        PrescriptionItem i2 = item(2L, d2);
        PrescriptionItem i3 = item(3L, shortName);

        List<SafetyWarning> warnings = DoctorPrescriptionService.checkSafety(
                List.of(i1, i2, i3), "Dị ứng hải sản, paracetamol, nhóm b6x");

        assertThat(warnings).extracting(SafetyWarning::type)
                .contains("ALLERGY", "DUPLICATE_INGREDIENT");
        assertThat(warnings).filteredOn(w -> w.drugId().equals(3L)).isEmpty();
    }

    @Test
    void saveDraft_allowsEmptyItemsToClearDraftItems() {
        setupInProgressVisit(50L, 1L, null);
        Prescription rx = new Prescription();
        rx.setId(7L);
        rx.setAppointmentId(50L);
        rx.setStatus(Prescription.Status.DRAFT);
        when(prescriptions.lockByAppointmentId(50L)).thenReturn(Optional.of(rx));

        var view = service.saveDraft(10L, 50L, new SavePrescriptionRequest(List.of()));

        verify(items).deleteByPrescriptionId(7L);
        assertThat(view.items()).isEmpty();
    }

    @Test
    void signPrescription_blocksWhenWarningWithoutOverrideReason() {
        setupInProgressVisit(50L, 1L, "Dị ứng Amoxicillin");
        Prescription rx = new Prescription();
        rx.setId(7L);
        rx.setAppointmentId(50L);
        rx.setStatus(Prescription.Status.DRAFT);
        when(prescriptions.lockByAppointmentId(50L)).thenReturn(Optional.of(rx));
        when(prescriptions.findItems(7L)).thenReturn(List.of(item(1L, drug(1L, "Augmentin", "Amoxicillin"))));

        assertThatThrownBy(() -> service.signPrescription(10L, 50L, new SignPrescriptionRequest(null)))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("ALLERGY_OR_INTERACTION_WARNING");
    }

    @Test
    void signPrescription_generatesNationalRxCodeWhenValidOrOverridden() {
        setupInProgressVisit(50L, 1L, "Dị ứng Amoxicillin");
        Prescription rx = new Prescription();
        rx.setId(7L);
        rx.setAppointmentId(50L);
        rx.setStatus(Prescription.Status.DRAFT);
        when(prescriptions.lockByAppointmentId(50L)).thenReturn(Optional.of(rx));
        when(prescriptions.findItems(7L)).thenReturn(List.of(item(1L, drug(1L, "Augmentin", "Amoxicillin"))));

        var view = service.signPrescription(10L, 50L, new SignPrescriptionRequest("Bác sĩ đánh giá lợi ích vượt nguy cơ"));

        assertThat(view.status()).isEqualTo("SIGNED");
        assertThat(view.nationalRxCode()).isEqualTo("RX261208000007");
        assertThat(view.allergyOverrideReason()).isEqualTo("Bác sĩ đánh giá lợi ích vượt nguy cơ");
    }

    @Test
    void decideSubstitution_requiresNoteOnReject() {
        setupInProgressVisit(50L, 1L, null);
        Prescription rx = new Prescription();
        rx.setId(7L);
        rx.setAppointmentId(50L);
        rx.setStatus(Prescription.Status.SIGNED);
        when(prescriptions.lockById(7L)).thenReturn(Optional.of(rx));
        PrescriptionItem item = item(11L, drug(1L, "Thuốc A", "HoatChatA"));
        item.setPrescription(rx);
        item.setSubstituteDrug(drug(2L, "Thuốc B", "HoatChatA"));
        item.setSubstituteStatus(PrescriptionItem.SubstituteStatus.PENDING);
        when(items.findById(11L)).thenReturn(Optional.of(item));

        assertThatThrownBy(() -> service.decideSubstitution(10L, 7L, 11L, new SubstituteDecisionRequest(false, "  ")))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("NOTE_REQUIRED");
    }

    private void setupInProgressVisit(Long appointmentId, Long patientId, String allergy) {
        DoctorVisitContext ctx = new DoctorVisitContext(
                appointmentId, "BK000001", patientId, 100L, 10L, "BS. An", TODAY,
                1L, "Ca sáng", 1L, "Nội tổng quát", "P.101", (short) 1,
                "IN_PROGRESS", "Sốt", OffsetDateTime.now(FIXED_CLOCK), null);
        when(visits.requireVisitContext(appointmentId)).thenReturn(ctx);
        when(visits.lockOwnedInProgress(100L, appointmentId)).thenReturn(ctx);
        when(patients.requireActiveProfile(patientId)).thenReturn(new PatientProfile(
                patientId, "BN000001", "Nguyễn Văn A", LocalDate.of(1990, 1, 1),
                "Nam", null, "0901234567", null, null, null, null, allergy, "WEB", null, null));
    }

    private static Drug drug(Long id, String name, String ingredient) {
        Drug d = new Drug();
        d.setId(id);
        d.setName(name);
        d.setActiveIngredient(ingredient);
        d.setUnit("Viên");
        d.setSalePrice(BigDecimal.valueOf(5000));
        d.setActive(true);
        return d;
    }

    private static PrescriptionItem item(Long id, Drug d) {
        PrescriptionItem i = new PrescriptionItem();
        i.setId(id);
        i.setDrug(d);
        i.setQuantity(10);
        i.setDosage("Sáng 1, tối 1");
        i.setDays((short) 5);
        return i;
    }
}
