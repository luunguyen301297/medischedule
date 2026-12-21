package vn.medischedule.emr.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.service.AppointmentService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.domain.LabOrder;
import vn.medischedule.emr.domain.MedicalRecord;
import vn.medischedule.emr.dto.EmrDtos.FollowUp;
import vn.medischedule.emr.dto.EmrDtos.HistoryVisit;
import vn.medischedule.emr.dto.EmrDtos.LabResult;
import vn.medischedule.emr.dto.EmrDtos.LabValue;
import vn.medischedule.emr.dto.EmrDtos.PatientCard;
import vn.medischedule.emr.dto.EmrDtos.PatientHistory;
import vn.medischedule.emr.dto.EmrDtos.RecordDetail;
import vn.medischedule.emr.dto.EmrDtos.RecordSummary;
import vn.medischedule.emr.dto.EmrDtos.SummaryDiagnosis;
import vn.medischedule.emr.dto.EmrDtos.SummaryLab;
import vn.medischedule.emr.dto.EmrDtos.SummaryMedication;
import vn.medischedule.emr.dto.EmrDtos.SummaryVitals;
import vn.medischedule.emr.dto.EmrDtos.ReviewableVisit;
import vn.medischedule.emr.dto.EmrDtos.VisitInfo;
import vn.medischedule.emr.dto.EmrDtos.VitalSigns;
import vn.medischedule.emr.repository.LabOrderRepository;
import vn.medischedule.emr.repository.LabOrderRepository.LabOrderView;
import vn.medischedule.emr.repository.MedicalRecordRepository;
import vn.medischedule.emr.repository.MedicalRecordRepository.HistoryRowView;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionLine;
import vn.medischedule.pharmacy.service.PrescriptionService;
import vn.medischedule.storage.service.StorageService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

/**
 * Khu bệnh nhân: Lịch sử khám và Hồ sơ một lượt khám (chỉ đọc, chỉ bệnh án đã ký — GĐ-08).
 * Chiều phụ thuộc: emr → booking / patient / pharmacy / storage; booking không gọi emr.
 * Mọi tài nguyên không thuộc tài khoản trả 404 như không tồn tại (AC-35). Thiết kế: patient-history-tech-design.md §2.4–2.5
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EmrService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Loại file được mở thẳng trong trình duyệt; loại khác tải xuống dạng octet-stream (TL Action Item 2). */
    static final Set<String> INLINE_TYPES = Set.of("image/png", "image/jpeg", "image/webp", "application/pdf");

    private final MedicalRecordRepository records;
    private final LabOrderRepository labOrders;
    private final AppointmentService appointments;
    private final PatientService patients;
    private final PrescriptionService prescriptions;
    private final StorageService storage;
    private final ObjectMapper json;

    /** Đổi được trong test. */
    Clock clock = Clock.system(CLINIC_ZONE);

    /** File kết quả xét nghiệm; inline = được mở trong trình duyệt. */
    public record LabFile(byte[] bytes, String contentType, boolean inline) {}

    /** Lịch sử khám của hồ sơ thuộc tài khoản (mỗi tài khoản một hồ sơ); chưa có hồ sơ → profile null. */
    public PatientHistory history(Long userId) {
        PatientProfile profile = patients.ownedBy(userId).orElse(null);
        if (profile == null) {
            return new PatientHistory(null, 0, null, List.of());
        }
        List<HistoryVisit> visits = records.findHistoryRows(profile.id()).stream().map(EmrService::toVisit).toList();
        return new PatientHistory(card(profile), visits.size(), visits.isEmpty() ? null : visits.get(0).visitDate(),
                visits);
    }

    /**
     * Tổng hợp bệnh án (tab Hồ sơ bệnh án, AC-14…AC-21): cùng phạm vi Lịch sử khám (DONE + bệnh án đã ký). Bốn query
     * theo hồ sơ, không N+1.
     */
    public RecordSummary summary(Long userId) {
        PatientProfile profile = patients.ownedBy(userId).orElse(null);
        if (profile == null) {
            return new RecordSummary(List.of(), List.of(), List.of(), List.of());
        }
        List<SummaryDiagnosis> diagnoses = records.findHistoryRows(profile.id()).stream()
                .map(v -> new SummaryDiagnosis(v.getAppointmentId(), LocalDate.parse(v.getVisitDate()),
                        v.getSpecialtyName(), v.getDoctorName(), v.getIcd10Code(), v.getDiagnosis(),
                        v.getFollowUpDate() == null ? null : LocalDate.parse(v.getFollowUpDate())))
                .toList();

        Map<Long, List<PrescriptionLine>> rx = prescriptions.issuedItemsByAppointment(
                diagnoses.stream().map(SummaryDiagnosis::appointmentId).toList());
        List<SummaryMedication> medications = new ArrayList<>();
        for (SummaryDiagnosis d : diagnoses) { // diagnoses đã mới nhất trước
            rx.getOrDefault(d.appointmentId(), List.of())
                    .forEach(l -> medications.add(new SummaryMedication(d.appointmentId(), d.visitDate(), l)));
        }

        List<SummaryLab> labs = new ArrayList<>();
        for (LabOrderRepository.PatientLabView v : labOrders.findDoneForPatient(profile.id())) {
            LocalDate date = LocalDate.parse(v.getVisitDate());
            labValues(v.getResultValues())
                    .forEach(x -> labs.add(new SummaryLab(v.getAppointmentId(), date, v.getServiceName(), x)));
        }

        List<SummaryVitals> vitalRows = new ArrayList<>();
        for (MedicalRecordRepository.VitalsRowView v : records.findVitalsForPatient(profile.id())) {
            VitalSigns s = vitals(v.getVitalSigns());
            if (s.bp() != null || s.pulse() != null || s.temp() != null || s.spo2() != null || s.weight() != null) {
                vitalRows.add(new SummaryVitals(v.getAppointmentId(), LocalDate.parse(v.getVisitDate()), s));
            }
        }
        return new RecordSummary(diagnoses, medications, labs, vitalRows);
    }

    public record AiPatientContext(String allergyNote, List<String> diagnoses,
                                   List<String> medications, List<String> labs) {}

    /** Ngữ cảnh y tế giới hạn cho AI; chỉ gọi sau khi patient consent và kiểm sở hữu trong JWT. */
    @Transactional(readOnly = true)
    public AiPatientContext aiContext(Long userId) {
        PatientProfile profile = patients.ownedBy(userId).orElse(null);
        if (profile == null) return new AiPatientContext(null, List.of(), List.of(), List.of());
        RecordSummary summary = summary(userId);
        List<String> diagnoses = summary.diagnoses().stream()
                .filter(d -> d.diagnosis() != null)
                .limit(3)
                .map(d -> d.icd10Code() == null ? d.diagnosis() : d.icd10Code() + " - " + d.diagnosis())
                .toList();
        List<String> medications = prescriptions.currentMedicationContext(profile.id(), LocalDate.now(clock));
        List<String> labs = summary.labs().stream()
                .filter(l -> l.value().value() != null)
                .limit(5)
                .map(l -> l.serviceName() + ": " + l.value().value()
                        + (l.value().unit() == null ? "" : " " + l.value().unit()))
                .toList();
        return new AiPatientContext(profile.allergyNote(), diagnoses, medications, labs);
    }

    public RecordDetail detail(Long userId, Long appointmentId) {
        Owned o = requireRecord(userId, appointmentId);
        MedicalRecord mr = o.record;
        AppointmentRow row = o.row;

        LocalDate today = LocalDate.now(clock);
        FollowUp followUp = null;
        if (mr.getFollowUpDate() != null) {
            String code = appointments.bookedCodeOn(row.patientId(), mr.getFollowUpDate()).orElse(null);
            followUp = new FollowUp(mr.getFollowUpDate(), code, code == null && !mr.getFollowUpDate().isBefore(today));
        }
        List<LabResult> labs = labOrders.findForAppointment(appointmentId).stream().map(this::toLab).toList();
        return new RecordDetail(clinicTime(mr.getSignedAt()),
                new VisitInfo(row.id(), row.bookingCode(), row.visitDate(), row.workShiftName(), row.queueNumber(),
                        row.doctorName(), row.specialtyName(), row.roomName()),
                card(o.profile), vitals(mr.getVitalSigns()), mr.getSymptoms(), mr.getIcd10Code(), mr.getDiagnosis(),
                labs, prescriptions.forAppointment(appointmentId).orElse(null), mr.getAdvice(), followUp);
    }

    /** File kết quả của chỉ định thuộc đúng lượt khám đã ký của tài khoản; không có file → 404 FILE_NOT_FOUND. */
    public LabFile labFile(Long userId, Long appointmentId, Long labOrderId) {
        requireRecord(userId, appointmentId);
        LabOrder lo = labOrders.findById(labOrderId)
                .filter(l -> appointmentId.equals(l.getAppointmentId()))
                .filter(l -> l.getStatus() != LabOrder.Status.CANCELLED)
                .filter(l -> l.getResultFileKey() != null && !l.getResultFileKey().isBlank())
                .orElseThrow(() -> ApiException.notFound("FILE_NOT_FOUND", "Không tìm thấy file kết quả"));
        StorageService.StoredObject obj = storage.read(lo.getResultFileKey());
        String type = baseType(obj.contentType());
        boolean inline = INLINE_TYPES.contains(type);
        return new LabFile(obj.bytes(), inline ? type : "application/octet-stream", inline);
    }

    /**
     * Lượt khám nằm trong Lịch sử khám của tài khoản (bệnh án đã ký + lịch DONE, cùng điều kiện findHistoryRows) để đánh
     * giá; sai bất kỳ điều kiện nào → 404 RECORD_NOT_FOUND (visit-review AC-12). Không sửa requireRecord vì detail /
     * labFile đang dùng (TL Action Item 2).
     */
    public ReviewableVisit reviewableVisit(Long userId, Long appointmentId) {
        Owned o = requireRecord(userId, appointmentId);
        if (!"DONE".equals(o.row.status())) {
            throw recordNotFound();
        }
        return new ReviewableVisit(o.row.id(), o.row.patientId(),
                appointments.doctorStaffId(appointmentId).orElse(null), o.row.visitDate());
    }

    // ---------- Nội bộ ----------

    private record Owned(MedicalRecord record, AppointmentRow row, PatientProfile profile) {}

    /** Bệnh án đã ký + lượt khám + hồ sơ thuộc tài khoản; mọi trường hợp sai đều cùng 404 RECORD_NOT_FOUND. */
    private Owned requireRecord(Long userId, Long appointmentId) {
        MedicalRecord mr = records.findById(appointmentId)
                .filter(r -> r.getSignedAt() != null)
                .orElseThrow(EmrService::recordNotFound);
        AppointmentRow row = appointments.rowForRecord(appointmentId).orElseThrow(EmrService::recordNotFound);
        PatientProfile profile;
        try {
            profile = patients.requireOwned(row.patientId(), userId);
        } catch (ApiException e) {
            throw recordNotFound(); // hồ sơ của tài khoản khác: cùng mã như không tồn tại
        }
        return new Owned(mr, row, profile);
    }

    private static ApiException recordNotFound() {
        return ApiException.notFound("RECORD_NOT_FOUND", "Không tìm thấy hồ sơ khám");
    }

    private PatientCard card(PatientProfile p) {
        boolean expired = p.bhytValidTo() != null && p.bhytValidTo().isBefore(LocalDate.now(clock));
        return new PatientCard(p.id(), p.patientCode(), p.fullName(), p.dateOfBirth(), p.gender(),
                p.bhytNumber(), p.bhytRate(), p.bhytValidTo(), expired, p.allergyNote());
    }

    private static HistoryVisit toVisit(HistoryRowView v) {
        return new HistoryVisit(v.getAppointmentId(), LocalDate.parse(v.getVisitDate()), v.getWorkShiftName(),
                v.getDoctorName(), v.getSpecialtyId(), v.getSpecialtyName(), v.getIcd10Code(), v.getDiagnosis(),
                v.getLabCount() == null ? 0 : v.getLabCount(), v.getRxItemCount() == null ? 0 : v.getRxItemCount(),
                v.getRxStatus(), v.getFollowUpDate() == null ? null : LocalDate.parse(v.getFollowUpDate()));
    }

    private LabResult toLab(LabOrderView v) {
        boolean done = LabOrder.Status.DONE.name().equals(v.getStatus());
        return new LabResult(v.getId(), v.getServiceName(), v.getStatus(), clinicTime(v.getResultAt()),
                done ? v.getResultText() : null, done ? labValues(v.getResultValues()) : List.of(),
                done && Boolean.TRUE.equals(v.getHasFile()));
    }

    /** JSON sinh hiệu {bp, pulse, temp, spo2, weight}; hỏng → coi như rỗng, log warn, không 500. */
    VitalSigns vitals(String raw) {
        JsonNode n = parse(raw, "vital_signs");
        if (n == null || !n.isObject()) {
            return new VitalSigns(null, null, null, null, null);
        }
        return new VitalSigns(text(n, "bp"), text(n, "pulse"), text(n, "temp"), text(n, "spo2"), text(n, "weight"));
    }

    /** JSON chỉ số [{code, value, unit, ref_low, ref_high}]; mục hỏng bị bỏ qua. */
    List<LabValue> labValues(String raw) {
        JsonNode n = parse(raw, "result_values");
        List<LabValue> out = new ArrayList<>();
        if (n == null || !n.isArray()) {
            return out;
        }
        for (JsonNode item : n) {
            if (!item.isObject()) {
                continue;
            }
            String value = text(item, "value");
            String low = text(item, "ref_low");
            String high = text(item, "ref_high");
            out.add(new LabValue(text(item, "code"), value, text(item, "unit"), low, high, flag(value, low, high)));
        }
        return out;
    }

    /** HIGH / LOW / NORMAL khi giá trị là số và có ít nhất một ngưỡng là số; còn lại null. */
    static String flag(String value, String refLow, String refHigh) {
        BigDecimal v = number(value);
        BigDecimal low = number(refLow);
        BigDecimal high = number(refHigh);
        if (v == null || (low == null && high == null)) {
            return null;
        }
        if (high != null && v.compareTo(high) > 0) {
            return "HIGH";
        }
        if (low != null && v.compareTo(low) < 0) {
            return "LOW";
        }
        return "NORMAL";
    }

    private static BigDecimal number(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(s.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private JsonNode parse(String raw, String what) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return json.readTree(raw);
        } catch (Exception e) {
            log.warn("Bỏ qua {} không đọc được: {}", what, e.getMessage());
            return null;
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull() || v.isContainerNode()) {
            return null;
        }
        String s = v.asText().trim();
        return s.isEmpty() ? null : s;
    }

    private static String baseType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semi = contentType.indexOf(';');
        return (semi < 0 ? contentType : contentType.substring(0, semi)).trim().toLowerCase(Locale.ROOT);
    }

    private static OffsetDateTime clinicTime(OffsetDateTime at) {
        return at == null ? null : at.atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime();
    }

    private static OffsetDateTime clinicTime(Instant at) {
        return at == null ? null : at.atZone(CLINIC_ZONE).toOffsetDateTime();
    }
}
