package vn.medischedule.emr.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.service.AppointmentService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.domain.LabOrder;
import vn.medischedule.emr.domain.MedicalRecord;
import vn.medischedule.emr.dto.EmrDtos.LabValue;
import vn.medischedule.emr.dto.EmrDtos.PatientHistory;
import vn.medischedule.emr.dto.EmrDtos.RecordDetail;
import vn.medischedule.emr.dto.EmrDtos.ReviewableVisit;
import vn.medischedule.emr.repository.LabOrderRepository;
import vn.medischedule.emr.repository.LabOrderRepository.LabOrderView;
import vn.medischedule.emr.repository.MedicalRecordRepository;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.service.PrescriptionService;
import vn.medischedule.storage.service.StorageService;
import vn.medischedule.storage.service.StorageService.StoredObject;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Lịch sử khám / Hồ sơ khám của bệnh nhân (AC-21…AC-35, TL Action Item 2, 6). Không Spring, không DB. */
class EmrServiceTest {

    MedicalRecordRepository records = mock(MedicalRecordRepository.class);
    LabOrderRepository labOrders = mock(LabOrderRepository.class);
    AppointmentService appointments = mock(AppointmentService.class);
    PatientService patients = mock(PatientService.class);
    PrescriptionService prescriptions = mock(PrescriptionService.class);
    StorageService storage = mock(StorageService.class);
    EmrService service = new EmrService(records, labOrders, appointments, patients, prescriptions, storage,
            new ObjectMapper());

    static final LocalDate TODAY = LocalDate.of(2026, 11, 28);
    static final Long ME = 20L;
    static final Long APPT = 7L;

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(TODAY.atTime(9, 0).atZone(EmrService.CLINIC_ZONE).toInstant(), EmrService.CLINIC_ZONE);
        when(appointments.rowForRecord(APPT)).thenReturn(Optional.of(row(44L)));
        when(patients.requireOwned(44L, ME)).thenReturn(profile(44L, TODAY.minusDays(1)));
        when(patients.requireOwned(99L, ME))
                .thenThrow(ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
        when(prescriptions.forAppointment(APPT)).thenReturn(Optional.empty());
        when(appointments.bookedCodeOn(any(), any())).thenReturn(Optional.empty());
    }

    // ---------- Phân quyền / điều kiện xem ----------

    @Test
    void unsignedRecordIsNotFound() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(null)));
        assertCode(() -> service.detail(ME, APPT), "RECORD_NOT_FOUND");
        when(records.findById(APPT)).thenReturn(Optional.empty());
        assertCode(() -> service.detail(ME, APPT), "RECORD_NOT_FOUND");
        verify(appointments, never()).rowForRecord(any());
    }

    @Test
    void otherAccountsRecordIsSameNotFound() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(OffsetDateTime.now())));
        when(appointments.rowForRecord(APPT)).thenReturn(Optional.of(row(99L)));
        assertCode(() -> service.detail(ME, APPT), "RECORD_NOT_FOUND");
        assertCode(() -> service.labFile(ME, APPT, 1L), "RECORD_NOT_FOUND");
        verify(storage, never()).read(any());
    }

    @Test
    void detailMapsVitalsLabsFollowUpAndBhytExpiry() {
        MedicalRecord mr = record(OffsetDateTime.now());
        mr.setVitalSigns("{\"bp\": \"120/80\", \"pulse\": 92, \"temp\": null}");
        mr.setFollowUpDate(TODAY.plusDays(7));
        when(records.findById(APPT)).thenReturn(Optional.of(mr));
        LabOrderView done = lab(1L, "DONE", "[{\"code\":\"WBC\",\"value\":11.2,\"unit\":\"G/L\",\"ref_low\":4,\"ref_high\":10}]");
        LabOrderView waiting = lab(2L, "ORDERED", "[{\"code\":\"X\",\"value\":1}]");
        when(labOrders.findForAppointment(APPT)).thenReturn(List.of(done, waiting));

        RecordDetail d = service.detail(ME, APPT);

        assertThat(d.vitals().bp()).isEqualTo("120/80");
        assertThat(d.vitals().pulse()).isEqualTo("92");
        assertThat(d.vitals().temp()).isNull();
        assertThat(d.patient().bhytExpired()).isTrue();
        assertThat(d.labOrders().get(0).values()).extracting(LabValue::flag).containsExactly("HIGH");
        assertThat(d.labOrders().get(0).hasFile()).isTrue();
        // Chờ kết quả: không trả chỉ số (AC-30)
        assertThat(d.labOrders().get(1).values()).isEmpty();
        assertThat(d.labOrders().get(1).hasFile()).isFalse();
        assertThat(d.followUp().canBook()).isTrue();
        assertThat(d.followUp().bookingCode()).isNull();
        assertThat(d.prescription()).isNull();
    }

    @Test
    void followUpWithBookingShowsCodeAndPastDateCannotBook() {
        MedicalRecord mr = record(OffsetDateTime.now());
        mr.setFollowUpDate(TODAY.plusDays(3));
        when(records.findById(APPT)).thenReturn(Optional.of(mr));
        when(appointments.bookedCodeOn(44L, TODAY.plusDays(3))).thenReturn(Optional.of("MAU24AAA"));
        assertThat(service.detail(ME, APPT).followUp().bookingCode()).isEqualTo("MAU24AAA");
        assertThat(service.detail(ME, APPT).followUp().canBook()).isFalse();

        mr.setFollowUpDate(TODAY.minusDays(1));
        assertThat(service.detail(ME, APPT).followUp().canBook()).isFalse();
    }

    @Test
    void brokenJsonIsIgnoredNot500() {
        MedicalRecord mr = record(OffsetDateTime.now());
        mr.setVitalSigns("{hỏng");
        when(records.findById(APPT)).thenReturn(Optional.of(mr));
        LabOrderView broken = lab(1L, "DONE", "[hỏng");
        when(labOrders.findForAppointment(APPT)).thenReturn(List.of(broken));

        RecordDetail d = service.detail(ME, APPT);

        assertThat(d.vitals().bp()).isNull();
        assertThat(d.labOrders().get(0).values()).isEmpty();
    }

    // ---------- Đánh giá chỉ số ----------

    @Test
    void flagHighLowNormalOrNull() {
        assertThat(EmrService.flag("11.2", "4", "10")).isEqualTo("HIGH");
        assertThat(EmrService.flag("140", "150", "400")).isEqualTo("LOW");
        assertThat(EmrService.flag("135", "120", "160")).isEqualTo("NORMAL");
        assertThat(EmrService.flag("10", "4", "10")).isEqualTo("NORMAL"); // đúng biên là bình thường
        assertThat(EmrService.flag("18", null, "5")).isEqualTo("HIGH");   // chỉ có ngưỡng trên
        assertThat(EmrService.flag("O+", "1", "2")).isNull();             // không phải số
        assertThat(EmrService.flag("5", null, null)).isNull();            // không có khoảng tham chiếu
        assertThat(service.labValues("[{\"code\":\"A\",\"value\":\"5,5\",\"ref_low\":\"3,9\",\"ref_high\":\"6,4\"}]"))
                .extracting(LabValue::flag).containsExactly("NORMAL");
    }

    // ---------- Lịch sử ----------

    @Test
    void historyOfOwnedProfileAndEmptyAccount() {
        when(patients.ownedBy(ME)).thenReturn(Optional.of(profile(44L, null)));
        when(records.findHistoryRows(44L)).thenReturn(List.of());
        PatientHistory h = service.history(ME);
        assertThat(h.profile().id()).isEqualTo(44L);
        assertThat(h.visitCount()).isZero();
        assertThat(h.lastVisitDate()).isNull();

        when(patients.ownedBy(ME)).thenReturn(Optional.empty());
        assertThat(service.history(ME).profile()).isNull();
    }

    // ---------- Đánh giá lượt khám (visit-review AC-12, TL Action Item 2) ----------

    @Test
    void reviewableVisitReturnsSnapshotForDoneSignedVisit() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(OffsetDateTime.now())));
        when(appointments.doctorStaffId(APPT)).thenReturn(Optional.of(300L));
        ReviewableVisit v = service.reviewableVisit(ME, APPT);
        assertThat(v.appointmentId()).isEqualTo(APPT);
        assertThat(v.patientId()).isEqualTo(44L);
        assertThat(v.doctorStaffId()).isEqualTo(300L);
        assertThat(v.visitDate()).isEqualTo(TODAY.minusDays(5));
    }

    @Test
    void reviewableVisitRejectsVisitNotDone() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(OffsetDateTime.now())));
        when(appointments.rowForRecord(APPT)).thenReturn(Optional.of(row(44L, "IN_PROGRESS")));
        assertCode(() -> service.reviewableVisit(ME, APPT), "RECORD_NOT_FOUND");
        // detail không đổi hành vi: vẫn xem được bệnh án đã ký dù lịch chưa DONE
        assertThat(service.detail(ME, APPT).visit().appointmentId()).isEqualTo(APPT);
    }

    @Test
    void reviewableVisitRejectsUnsignedOrOtherAccount() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(null)));
        assertCode(() -> service.reviewableVisit(ME, APPT), "RECORD_NOT_FOUND");
        when(records.findById(APPT)).thenReturn(Optional.of(record(OffsetDateTime.now())));
        when(appointments.rowForRecord(APPT)).thenReturn(Optional.of(row(99L)));
        assertCode(() -> service.reviewableVisit(ME, APPT), "RECORD_NOT_FOUND");
    }

    // ---------- File kết quả ----------

    @Test
    void labFileInlineOnlyForImagesAndPdf() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(OffsetDateTime.now())));
        when(labOrders.findById(1L)).thenReturn(Optional.of(labOrder(APPT, "k/a.png")));
        when(storage.read("k/a.png")).thenReturn(new StoredObject(new byte[]{1}, "image/png"));
        EmrService.LabFile png = service.labFile(ME, APPT, 1L);
        assertThat(png.inline()).isTrue();
        assertThat(png.contentType()).isEqualTo("image/png");

        when(storage.read("k/a.png")).thenReturn(new StoredObject(new byte[]{1}, "text/html; charset=utf-8"));
        EmrService.LabFile html = service.labFile(ME, APPT, 1L);
        assertThat(html.inline()).isFalse();
        assertThat(html.contentType()).isEqualTo("application/octet-stream");
    }

    @Test
    void labFileOfOtherAppointmentOrWithoutKeyIsFileNotFound() {
        when(records.findById(APPT)).thenReturn(Optional.of(record(OffsetDateTime.now())));
        when(labOrders.findById(1L)).thenReturn(Optional.of(labOrder(8L, "k/a.png")));
        assertCode(() -> service.labFile(ME, APPT, 1L), "FILE_NOT_FOUND");
        when(labOrders.findById(2L)).thenReturn(Optional.of(labOrder(APPT, null)));
        assertCode(() -> service.labFile(ME, APPT, 2L), "FILE_NOT_FOUND");
        verify(storage, never()).read(any());
    }

    // ---------- Hỗ trợ ----------

    private static MedicalRecord record(OffsetDateTime signedAt) {
        MedicalRecord mr = new MedicalRecord();
        mr.setAppointmentId(APPT);
        mr.setSymptoms("Ho");
        mr.setDiagnosis("Viêm phế quản cấp");
        mr.setIcd10Code("J20.9");
        mr.setSignedAt(signedAt);
        return mr;
    }

    private static AppointmentRow row(Long patientId) {
        return row(patientId, "DONE");
    }

    private static AppointmentRow row(Long patientId, String status) {
        return new AppointmentRow(APPT, "MAU24AAA", TODAY.minusDays(5), 1L, "Sáng", "07:00", "11:30", null, null,
                status, "WEB", false, patientId, "BN000044", "Mẫu", "0912000111", null, 100L, "BS A", 3L, "Nội",
                "P101", (short) 3, null, null, null, null, null, (short) 0);
    }

    private static PatientProfile profile(Long id, LocalDate bhytValidTo) {
        return new PatientProfile(id, "BN0000" + id, "Mẫu", LocalDate.of(1988, 4, 12), "Nữ", null,
                "0912000111", null, "DN4010123456789", bhytValidTo, (short) 80, "Penicillin", "APP", null, null);
    }

    private static LabOrderView lab(Long id, String status, String values) {
        LabOrderView v = mock(LabOrderView.class);
        when(v.getId()).thenReturn(id);
        when(v.getServiceName()).thenReturn("Công thức máu");
        when(v.getStatus()).thenReturn(status);
        when(v.getResultValues()).thenReturn(values);
        when(v.getHasFile()).thenReturn(true);
        return v;
    }

    private static LabOrder labOrder(Long appointmentId, String key) {
        LabOrder lo = new LabOrder();
        lo.setAppointmentId(appointmentId);
        lo.setStatus(LabOrder.Status.DONE);
        lo.setResultFileKey(key);
        lo.setResultAt(TODAY.atTime(LocalTime.NOON).atZone(EmrService.CLINIC_ZONE).toOffsetDateTime());
        return lo;
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }
}
