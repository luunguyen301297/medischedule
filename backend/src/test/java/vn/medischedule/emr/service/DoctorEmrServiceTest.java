package vn.medischedule.emr.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.aftercare.dto.CarePlanDtos.CreateCarePlanRequest;
import vn.medischedule.aftercare.dto.CarePlanDtos.ThresholdRule;
import vn.medischedule.aftercare.service.CarePlanService;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorVisitContext;
import vn.medischedule.booking.service.DoctorQueueService;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.domain.LabOrder;
import vn.medischedule.emr.domain.MedicalRecord;
import vn.medischedule.emr.dto.DoctorEmrDtos.SaveRecordRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.VitalSignsInput;
import vn.medischedule.emr.repository.LabOrderRepository;
import vn.medischedule.emr.repository.MedicalRecordRepository;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.service.DoctorPrescriptionService;
import vn.medischedule.pharmacy.service.PrescriptionService;
import vn.medischedule.storage.service.StorageService;
import vn.medischedule.system.service.AuditLogService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DoctorEmrServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Clock FIXED_CLOCK = Clock.fixed(TODAY.atTime(10, 0).atZone(ZONE).toInstant(), ZONE);

    private MedicalRecordRepository records;
    private LabOrderRepository labOrders;
    private DoctorQueueService visits;
    private PatientService patients;
    private DoctorPrescriptionService doctorRx;
    private PrescriptionService publicRx;
    private StorageService storage;
    private PriceListService prices;
    private CarePlanService carePlans;
    private AuditLogService audit;
    private ClinicCatalogService catalog;
    private AuthService auth;
    private DoctorEmrService service;

    @BeforeEach
    void setUp() {
        records = mock(MedicalRecordRepository.class);
        labOrders = mock(LabOrderRepository.class);
        visits = mock(DoctorQueueService.class);
        patients = mock(PatientService.class);
        doctorRx = mock(DoctorPrescriptionService.class);
        publicRx = mock(PrescriptionService.class);
        storage = mock(StorageService.class);
        prices = mock(PriceListService.class);
        carePlans = mock(CarePlanService.class);
        audit = mock(AuditLogService.class);
        catalog = mock(ClinicCatalogService.class);
        auth = mock(AuthService.class);

        service = new DoctorEmrService(records, labOrders, visits, patients, doctorRx, publicRx, storage,
                prices, carePlans, audit, catalog, auth, new ObjectMapper());
        service.clock = FIXED_CLOCK;

        when(auth.get(10L)).thenReturn(new UserResponse(10L, "bs.an@med.vn", "bsan", "BS. An", "0900000001", "DOCTOR", true, null, null));
        when(auth.get(20L)).thenReturn(new UserResponse(20L, "bs.binh@med.vn", "bsbinh", "BS. Bình", "0900000002", "DOCTOR", true, null, null));
        when(catalog.requireDoctorStaff(10L)).thenReturn(
                new DoctorStaffInfo(100L, 10L, "BS. An", 1L, "Nội tổng quát", "ThS", "CCHN-01"));
        when(catalog.requireDoctorStaff(20L)).thenReturn(
                new DoctorStaffInfo(200L, 20L, "BS. Bình", 2L, "Tim mạch", "BSCKI", "CCHN-02"));

        DoctorVisitContext ctx = new DoctorVisitContext(
                50L, "BK000001", 1L, 100L, 10L, "BS. An", TODAY,
                1L, "Ca sáng", 1L, "Nội tổng quát", "P.101", (short) 1,
                "IN_PROGRESS", "Ho sốt", OffsetDateTime.now(FIXED_CLOCK), null);
        when(visits.requireVisitContext(50L)).thenReturn(ctx);
        when(visits.lockOwnedInProgress(100L, 50L)).thenReturn(ctx);
    }

    @Test
    void saveRecordDraft_rejectsNaNAndReturnsAllInvalidFieldsTogether() {
        assertThatThrownBy(() -> service.saveRecordDraft(10L, 50L, new SaveRecordRequest(
                "Sốt", null, new VitalSignsInput("abc", "80", "NaN", "120", "60"),
                null, null, null, TODAY)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo("INVALID_CLINICAL_DATA");
                    assertThat(api.getFields()).containsKeys("bp", "temp", "spo2", "followUpDate");
                });
    }

    @Test
    void completeAndSign_rejectsMissingIcdOrUnsignedDraftRx() {
        MedicalRecord mr = new MedicalRecord();
        mr.setAppointmentId(50L);
        mr.setSymptoms("Sốt");
        when(records.findById(50L)).thenReturn(Optional.of(mr));

        assertThatThrownBy(() -> service.completeAndSign(10L, 50L))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("RECORD_INCOMPLETE");

        mr.setIcd10Code("J00");
        mr.setDiagnosis("Viêm mũi họng cấp");
        when(doctorRx.hasUnsignedDraftWithItems(50L)).thenReturn(true);

        assertThatThrownBy(() -> service.completeAndSign(10L, 50L))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("PRESCRIPTION_NOT_SIGNED");
    }

    @Test
    void completeAndSign_locksRecordAndCompletesVisit() {
        MedicalRecord mr = new MedicalRecord();
        mr.setAppointmentId(50L);
        mr.setIcd10Code("J00");
        mr.setDiagnosis("Viêm mũi họng cấp");
        when(records.findById(50L)).thenReturn(Optional.of(mr));
        when(doctorRx.hasUnsignedDraftWithItems(50L)).thenReturn(false);
        when(records.saveAndFlush(mr)).thenReturn(mr);

        var view = service.completeAndSign(10L, 50L);

        assertThat(view.signedAt()).isNotNull();
        assertThat(mr.getSignedBy()).isEqualTo(100L);
        verify(visits).completeVisitByDoctor(50L, 100L);
    }

    @Test
    void labFile_blocksNonOwnerDoctorOnUnsignedVisitAndAuditsOnSignedVisit() {
        LabOrder lo = new LabOrder();
        lo.setId(9L);
        lo.setAppointmentId(50L);
        lo.setStatus(LabOrder.Status.DONE);
        lo.setResultFileKey("private/lab/test.pdf");
        when(labOrders.findById(9L)).thenReturn(Optional.of(lo));
        when(records.findById(50L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.labFile(20L, 9L))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("FORBIDDEN_APPOINTMENT");
    }

    @Test
    void createCarePlan_requiresInProgressVisitWithDoctor() {
        PatientProfile p = new PatientProfile(
                1L, "BN000001", "Nguyễn Văn A", LocalDate.of(1990, 1, 1),
                "Nam", "079090001234", "0901234567", null, null, null, null, null, "WEB", null, null);
        when(patients.requireActiveProfile(1L)).thenReturn(p);
        when(visits.hasInProgressVisitWithPatient(100L, 1L)).thenReturn(false);

        assertThatThrownBy(() -> service.createCarePlan(10L, 1L, new CreateCarePlanRequest(
                "I10", List.of(new ThresholdRule("BP_SYS", BigDecimal.valueOf(140), BigDecimal.valueOf(160))), List.of("07:00"))))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("VISIT_NOT_IN_PROGRESS");
    }

    @Test
    void patientEmrRecordDetailAndExportRecord_writeAuditLog() {
        PatientProfile p = new PatientProfile(
                1L, "BN000001", "Nguyễn Văn A", LocalDate.of(1990, 1, 1),
                "Nam", "079090001234", "0901234567", null, null, null, null, null, "WEB", null, null);
        when(patients.requireActiveProfile(1L)).thenReturn(p);
        when(records.findHistoryRows(1L)).thenReturn(List.of());
        when(carePlans.byPatient(1L)).thenReturn(List.of());

        service.patientEmr(10L, 1L);
        verify(audit).log(eq(10L), eq("RECORD_VIEW"), eq("patient"), eq(1L), any());

        DoctorVisitContext doneCtx = new DoctorVisitContext(
                50L, "BK000001", 1L, 100L, 10L, "BS. An", TODAY,
                1L, "Ca sáng", 1L, "Nội tổng quát", "P.101", (short) 1,
                "DONE", "Ho sốt", OffsetDateTime.now(FIXED_CLOCK), OffsetDateTime.now(FIXED_CLOCK));
        when(visits.requireVisitContext(50L)).thenReturn(doneCtx);
        MedicalRecord signed = new MedicalRecord();
        signed.setAppointmentId(50L);
        signed.setIcd10Code("J00");
        signed.setDiagnosis("Viêm mũi họng cấp");
        signed.setSignedAt(OffsetDateTime.now(FIXED_CLOCK));
        when(records.findById(50L)).thenReturn(Optional.of(signed));
        when(labOrders.findForAppointment(50L)).thenReturn(List.of());
        when(publicRx.forAppointment(50L)).thenReturn(Optional.empty());

        service.recordDetail(20L, 50L);
        verify(audit).log(eq(20L), eq("RECORD_VIEW"), eq("medical_record"), eq(50L), any());

        service.exportRecord(10L, 50L);
        verify(audit).log(eq(10L), eq("RECORD_EXPORT"), eq("medical_record"), eq(50L), any());
    }
}
