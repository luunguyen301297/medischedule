package vn.medischedule.emr.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.aftercare.dto.CarePlanDtos.CarePlanRow;
import vn.medischedule.aftercare.dto.CarePlanDtos.CreateCarePlanRequest;
import vn.medischedule.aftercare.service.CarePlanService;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorVisitContext;
import vn.medischedule.booking.service.DoctorQueueService;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.domain.LabOrder;
import vn.medischedule.emr.domain.MedicalRecord;
import vn.medischedule.emr.dto.DoctorEmrDtos.CreateLabOrderRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.DoctorSignedRecord;
import vn.medischedule.emr.dto.DoctorEmrDtos.LabResultRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.LabValueInput;
import vn.medischedule.emr.dto.DoctorEmrDtos.MedicalRecordView;
import vn.medischedule.emr.dto.DoctorEmrDtos.PatientEmrOverview;
import vn.medischedule.emr.dto.DoctorEmrDtos.SaveRecordRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.VisitWorkspace;
import vn.medischedule.emr.dto.DoctorEmrDtos.VitalSignsInput;
import vn.medischedule.emr.dto.EmrDtos.HistoryVisit;
import vn.medischedule.emr.dto.EmrDtos.LabResult;
import vn.medischedule.emr.dto.EmrDtos.LabValue;
import vn.medischedule.emr.dto.EmrDtos.VitalSigns;
import vn.medischedule.emr.repository.LabOrderRepository;
import vn.medischedule.emr.repository.LabOrderRepository.LabOrderView;
import vn.medischedule.emr.repository.MedicalRecordRepository;
import vn.medischedule.emr.repository.MedicalRecordRepository.HistoryRowView;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.DoctorPrescriptionView;
import vn.medischedule.pharmacy.service.DoctorPrescriptionService;
import vn.medischedule.pharmacy.service.PrescriptionService;
import vn.medischedule.storage.service.StorageService;
import vn.medischedule.system.service.AuditLogService;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Nghiệp vụ Khám bệnh (D1) và Tra cứu EMR (D5) dành cho Bác sĩ.
 * Tuân thủ chặt chiều phụ thuộc: emr → pharmacy / booking / aftercare / patient / billing / storage / system / clinic.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class DoctorEmrService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final long MAX_LAB_FILE_BYTES = 10 * 1024 * 1024;
    private static final Map<String, String> ALLOWED_LAB_TYPES = Map.of(
            "image/png", "png",
            "image/jpeg", "jpg",
            "image/webp", "webp",
            "application/pdf", "pdf");
    private static final Set<String> INLINE_TYPES = Set.of("image/png", "image/jpeg", "image/webp", "application/pdf");

    private final MedicalRecordRepository records;
    private final LabOrderRepository labOrders;
    private final DoctorQueueService visits;
    private final PatientService patients;
    private final DoctorPrescriptionService doctorRx;
    private final PrescriptionService publicRx;
    private final StorageService storage;
    private final PriceListService prices;
    private final CarePlanService carePlans;
    private final AuditLogService audit;
    private final ClinicCatalogService catalog;
    private final AuthService auth;
    private final ObjectMapper json;

    @Autowired(required = false)
    private NotificationService notifications;

    Clock clock = Clock.system(CLINIC_ZONE);

    // ---------- D1: Khám bệnh & bệnh án ----------

    @Transactional(readOnly = true)
    public VisitWorkspace visitWorkspace(Long userId, Long appointmentId) {
        DoctorVisitContext visit = visits.requireVisitContext(appointmentId);
        ensureCanViewVisit(userId, visit);
        PatientProfile patient = patients.requireActiveProfile(visit.patientId());
        MedicalRecordView record = records.findById(appointmentId)
                .map(this::toRecordView)
                .orElse(new MedicalRecordView(appointmentId, visit.symptoms(), null,
                        new VitalSigns(null, null, null, null, null),
                        null, null, null, null, null, null));
        List<LabResult> labs = labOrders.findForAppointment(appointmentId).stream().map(this::toLab).toList();
        DoctorPrescriptionView rx = doctorRx.forDoctorVisit(appointmentId, patient).orElse(null);
        List<CarePlanRow> plans = carePlans.byPatient(visit.patientId());
        List<HistoryVisit> previous = records.findHistoryRows(visit.patientId()).stream()
                .filter(v -> !appointmentId.equals(v.getAppointmentId()))
                .map(DoctorEmrService::toVisit)
                .toList();
        return new VisitWorkspace(visit, patient, record, labs, rx, plans, previous);
    }

    /** Chẩn đoán và tiền sử đã lưu của lượt khám, cho AI soát đơn thuốc. */
    public record ClinicalNote(String icd10Code, String diagnosis, String medicalHistory) {}

    @Transactional(readOnly = true)
    public ClinicalNote clinicalNote(Long appointmentId) {
        return records.findById(appointmentId)
                .map(r -> new ClinicalNote(r.getIcd10Code(), r.getDiagnosis(), r.getMedicalHistory()))
                .orElse(new ClinicalNote(null, null, null));
    }

    public MedicalRecordView saveRecordDraft(Long userId, Long appointmentId, SaveRecordRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        // Khóa dòng Appointment cha trước để chặn đua tạo mới bệnh án 1-1 khi click đúp
        DoctorVisitContext visit = visits.lockOwnedInProgress(doc.staffId(), appointmentId);

        MedicalRecord mr = records.findById(appointmentId).orElseGet(() -> {
            MedicalRecord r = new MedicalRecord();
            r.setAppointmentId(appointmentId);
            return r;
        });
        if (mr.getSignedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "RECORD_LOCKED", "Bệnh án đã được ký, không thể chỉnh sửa");
        }
        validateRecordFields(req.vitals(), req.followUpDate(), visit.visitDate());

        mr.setSymptoms(blankToNull(req.symptoms()));
        mr.setMedicalHistory(blankToNull(req.medicalHistory()));
        mr.setVitalSigns(serializeVitals(req.vitals()));
        String icd = blankToNull(req.icd10Code());
        mr.setIcd10Code(icd == null ? null : icd.toUpperCase());
        mr.setDiagnosis(blankToNull(req.diagnosis()));
        mr.setAdvice(blankToNull(req.advice()));
        mr.setFollowUpDate(req.followUpDate());
        return toRecordView(records.saveAndFlush(mr));
    }

    public MedicalRecordView completeAndSign(Long userId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        visits.lockOwnedInProgress(doc.staffId(), appointmentId);

        MedicalRecord mr = records.findById(appointmentId)
                .orElseThrow(() -> ApiException.validation("RECORD_INCOMPLETE",
                        "Vui lòng nhập chẩn đoán và mã ICD-10 trước khi ký hoàn tất bệnh án",
                        Map.of("icd10Code", "Nhập mã ICD-10", "diagnosis", "Nhập chẩn đoán")));
        if (mr.getSignedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "RECORD_ALREADY_SIGNED", "Bệnh án đã được ký trước đó");
        }
        Map<String, String> missing = new LinkedHashMap<>();
        if (mr.getIcd10Code() == null || mr.getIcd10Code().isBlank()) {
            missing.put("icd10Code", "Bắt buộc nhập mã ICD-10 khi ký bệnh án");
        }
        if (mr.getDiagnosis() == null || mr.getDiagnosis().isBlank()) {
            missing.put("diagnosis", "Bắt buộc nhập chẩn đoán khi ký bệnh án");
        }
        if (!missing.isEmpty()) {
            throw ApiException.validation("RECORD_INCOMPLETE",
                    "Bắt buộc nhập đầy đủ mã ICD-10 và chẩn đoán trước khi hoàn tất khám", missing);
        }
        if (doctorRx.hasUnsignedDraftWithItems(appointmentId)) {
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_NOT_SIGNED",
                    "Đơn thuốc nháp chưa được ký số, vui lòng ký đơn hoặc xóa thuốc trước khi hoàn tất khám");
        }
        mr.setSignedAt(OffsetDateTime.now(clock));
        mr.setSignedBy(doc.staffId());
        MedicalRecord saved = records.saveAndFlush(mr);
        visits.completeVisitByDoctor(appointmentId, doc.staffId());
        if (notifications != null) {
            String content = "BS %s đã hoàn tất khám lượt #%d — chờ lễ tân kiểm tra thanh toán/check-out."
                    .formatted(doc.fullName(), appointmentId);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("appointmentId", appointmentId);
            payload.put("route", "/admin/reception?tab=checkout");
            notifications.sendInAppToRoleSafe(RoleCode.RECEPTIONIST, Notification.Type.DOCTOR_VISIT_COMPLETED,
                    appointmentId, content, payload, userId);
        }
        return toRecordView(saved);
    }

    // ---------- D1: Cận lâm sàng ----------

    @Transactional(readOnly = true)
    public List<ServiceResponse> labServices(Long userId) {
        requireDoctorOrAdmin(userId);
        return prices.list(vn.medischedule.billing.domain.MedicalService.Type.LAB, null, null, false).stream()
                .filter(ServiceResponse::active)
                .toList();
    }

    public List<LabResult> createLabOrder(Long userId, Long appointmentId, CreateLabOrderRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        visits.lockOwnedInProgress(doc.staffId(), appointmentId);
        prices.requireActiveLab(req.serviceId());

        LabOrder lo = new LabOrder();
        lo.setAppointmentId(appointmentId);
        lo.setServiceId(req.serviceId());
        lo.setStatus(LabOrder.Status.ORDERED);
        labOrders.saveAndFlush(lo);
        return labOrders.findForAppointment(appointmentId).stream().map(this::toLab).toList();
    }

    public List<LabResult> cancelLabOrder(Long userId, Long labOrderId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        LabOrder lo = labOrders.findById(labOrderId)
                .orElseThrow(() -> ApiException.notFound("LAB_ORDER_NOT_FOUND", "Không tìm thấy chỉ định cận lâm sàng"));
        visits.lockOwnedInProgress(doc.staffId(), lo.getAppointmentId());
        if (lo.getStatus() != LabOrder.Status.ORDERED) {
            throw new ApiException(HttpStatus.CONFLICT, "LAB_ORDER_NOT_CANCELLABLE",
                    "Chỉ hủy được chỉ định đang ở trạng thái Đã chỉ định");
        }
        lo.setStatus(LabOrder.Status.CANCELLED);
        labOrders.saveAndFlush(lo);
        return labOrders.findForAppointment(lo.getAppointmentId()).stream().map(this::toLab).toList();
    }

    public List<LabResult> recordLabResult(Long userId, Long labOrderId, LabResultRequest req) {
        LabOrder lo = requireEditableLabOrder(userId, labOrderId);
        lo.setResultText(blankToNull(req.resultText()));
        lo.setResultValues(serializeLabValues(req.values()));
        lo.setStatus(LabOrder.Status.DONE);
        lo.setResultAt(OffsetDateTime.now(clock));
        labOrders.saveAndFlush(lo);
        return labOrders.findForAppointment(lo.getAppointmentId()).stream().map(this::toLab).toList();
    }

    public List<LabResult> uploadLabFile(Long userId, Long labOrderId, MultipartFile file) {
        LabOrder lo = requireEditableLabOrder(userId, labOrderId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("FILE_REQUIRED", "Vui lòng chọn tệp kết quả để tải lên");
        }
        String oldKey = lo.getResultFileKey();
        String newKey = storage.uploadPrivate(
                file, "lab", ALLOWED_LAB_TYPES, MAX_LAB_FILE_BYTES,
                ApiException.badRequest("INVALID_LAB_FILE", "Chỉ nhận ảnh PNG, JPG, WEBP hoặc tài liệu PDF"),
                ApiException.badRequest("LAB_FILE_TOO_LARGE", "Tệp kết quả tối đa 10 MB"));
        lo.setResultFileKey(newKey);
        if (lo.getStatus() == LabOrder.Status.ORDERED) {
            lo.setStatus(LabOrder.Status.DONE);
            lo.setResultAt(OffsetDateTime.now(clock));
        }
        labOrders.saveAndFlush(lo);
        if (oldKey != null && !oldKey.isBlank()) {
            storage.delete(oldKey);
        }
        return labOrders.findForAppointment(lo.getAppointmentId()).stream().map(this::toLab).toList();
    }

    public EmrService.LabFile labFile(Long userId, Long labOrderId) {
        requireDoctorOrAdmin(userId);
        LabOrder lo = labOrders.findById(labOrderId)
                .filter(l -> l.getStatus() != LabOrder.Status.CANCELLED)
                .filter(l -> l.getResultFileKey() != null && !l.getResultFileKey().isBlank())
                .orElseThrow(() -> ApiException.notFound("FILE_NOT_FOUND", "Không tìm thấy file kết quả"));

        DoctorVisitContext visit = visits.requireVisitContext(lo.getAppointmentId());
        Optional<MedicalRecord> mr = records.findById(lo.getAppointmentId());
        boolean signed = mr.isPresent() && mr.get().getSignedAt() != null && "DONE".equals(visit.status());
        if (!signed) {
            // Ca chưa ký bệnh án: chỉ bác sĩ phụ trách lượt khám hoặc ADMIN mới được xem tệp CLS
            ensureCanViewVisit(userId, visit);
        } else {
            audit.log(userId, "RECORD_VIEW", "lab_order", labOrderId, Map.of(
                    "appointmentId", lo.getAppointmentId(),
                    "patientId", visit.patientId()));
        }

        StorageService.StoredObject obj = storage.read(lo.getResultFileKey());
        String type = baseType(obj.contentType());
        boolean inline = INLINE_TYPES.contains(type);
        return new EmrService.LabFile(obj.bytes(), inline ? type : "application/octet-stream", inline);
    }

    // ---------- D1: Kế hoạch theo dõi mạn tính ----------

    public CarePlanRow createCarePlan(Long userId, Long patientId, CreateCarePlanRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        patients.requireActiveProfile(patientId);
        if (!visits.hasInProgressVisitWithPatient(doc.staffId(), patientId)) {
            throw new ApiException(HttpStatus.CONFLICT, "VISIT_NOT_IN_PROGRESS",
                    "Chỉ lập kế hoạch theo dõi mạn tính cho bệnh nhân đang trong phiên khám của bạn");
        }
        return carePlans.createForDoctor(patientId, doc.staffId(), req);
    }

    // ---------- D5: Tra cứu EMR & Xuất trích sao ----------

    @Transactional(readOnly = true)
    public List<PatientProfile> searchPatients(Long userId, String q) {
        requireDoctorOrAdmin(userId);
        return patients.searchForDoctor(q);
    }

    public PatientEmrOverview patientEmr(Long userId, Long patientId) {
        requireDoctorOrAdmin(userId);
        PatientProfile profile = patients.requireActiveProfile(patientId);
        List<HistoryVisit> history = records.findHistoryRows(patientId).stream()
                .map(DoctorEmrService::toVisit)
                .toList();
        List<CarePlanRow> plans = carePlans.byPatient(patientId);
        audit.log(userId, "RECORD_VIEW", "patient", patientId, Map.of("patientCode", profile.patientCode()));
        return new PatientEmrOverview(profile, history, plans);
    }

    public DoctorSignedRecord recordDetail(Long userId, Long appointmentId) {
        requireDoctorOrAdmin(userId);
        DoctorSignedRecord detail = loadSignedRecord(appointmentId);
        audit.log(userId, "RECORD_VIEW", "medical_record", appointmentId, Map.of(
                "patientId", detail.patient().id(),
                "patientCode", detail.patient().patientCode()));
        return detail;
    }

    public DoctorSignedRecord exportRecord(Long userId, Long appointmentId) {
        requireDoctorOrAdmin(userId);
        DoctorSignedRecord detail = loadSignedRecord(appointmentId);
        audit.log(userId, "RECORD_EXPORT", "medical_record", appointmentId, Map.of(
                "patientId", detail.patient().id(),
                "patientCode", detail.patient().patientCode()));
        return detail;
    }

    // ---------- Nội bộ & Validate ----------

    private DoctorSignedRecord loadSignedRecord(Long appointmentId) {
        MedicalRecord mr = records.findById(appointmentId)
                .filter(r -> r.getSignedAt() != null)
                .orElseThrow(() -> ApiException.notFound("RECORD_NOT_FOUND", "Không tìm thấy bệnh án đã ký"));
        DoctorVisitContext visit = visits.requireVisitContext(appointmentId);
        if (!"DONE".equals(visit.status())) {
            throw ApiException.notFound("RECORD_NOT_FOUND", "Không tìm thấy bệnh án đã hoàn tất");
        }
        PatientProfile patient = patients.requireActiveProfile(visit.patientId());
        List<LabResult> labs = labOrders.findForAppointment(appointmentId).stream().map(this::toLab).toList();
        return new DoctorSignedRecord(
                clinicTime(mr.getSignedAt()), visit, patient, vitals(mr.getVitalSigns()),
                mr.getSymptoms(), mr.getMedicalHistory(), mr.getIcd10Code(), mr.getDiagnosis(),
                labs, publicRx.forAppointment(appointmentId).orElse(null), mr.getAdvice(), mr.getFollowUpDate());
    }

    private void requireDoctorOrAdmin(Long userId) {
        if (RoleCode.ADMIN.equals(auth.get(userId).role())) {
            return;
        }
        catalog.requireDoctorStaff(userId);
    }

    private void ensureCanViewVisit(Long userId, DoctorVisitContext visit) {
        if (RoleCode.ADMIN.equals(auth.get(userId).role())) {
            return;
        }
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        if (!doc.staffId().equals(visit.doctorStaffId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_APPOINTMENT",
                    "Bạn không phải bác sĩ phụ trách lượt khám này");
        }
    }

    private LabOrder requireEditableLabOrder(Long userId, Long labOrderId) {
        LabOrder lo = labOrders.findById(labOrderId)
                .orElseThrow(() -> ApiException.notFound("LAB_ORDER_NOT_FOUND", "Không tìm thấy chỉ định cận lâm sàng"));
        if (lo.getStatus() == LabOrder.Status.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "LAB_ORDER_CANCELLED", "Chỉ định cận lâm sàng đã bị hủy");
        }
        if (records.findById(lo.getAppointmentId()).filter(r -> r.getSignedAt() != null).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "RECORD_LOCKED",
                    "Bệnh án đã được ký khóa, không thể chỉnh sửa kết quả cận lâm sàng");
        }
        DoctorVisitContext visit = visits.requireVisitContext(lo.getAppointmentId());
        boolean isAdmin = RoleCode.ADMIN.equals(auth.get(userId).role());
        if (!isAdmin) {
            DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
            if (!doc.staffId().equals(visit.doctorStaffId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_APPOINTMENT",
                        "Bạn không phụ trách lượt khám này");
            }
        }
        return lo;
    }

    static void validateRecordFields(VitalSignsInput v, LocalDate followUpDate, LocalDate visitDate) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (v != null) {
            String bp = blankToNull(v.bp());
            if (bp != null && !bp.matches("^\\d{2,3}/\\d{2,3}$")) {
                fields.put("bp", "Huyết áp không hợp lệ (ví dụ: 120/80)");
            }
            checkRange(fields, "pulse", v.pulse(), 20, 250, "Mạch phải nằm trong khoảng 20–250 lần/phút");
            checkRange(fields, "temp", v.temp(), 30, 45, "Nhiệt độ phải nằm trong khoảng 30–45 °C");
            checkRange(fields, "spo2", v.spo2(), 0, 100, "SpO2 phải nằm trong khoảng 0–100%");
            checkRange(fields, "weight", v.weight(), 0.5, 500, "Cân nặng phải nằm trong khoảng 0.5–500 kg");
        }
        if (followUpDate != null && !followUpDate.isAfter(visitDate)) {
            fields.put("followUpDate", "Ngày hẹn tái khám phải sau ngày khám (" + visitDate + ")");
        }
        if (!fields.isEmpty()) {
            String firstMessage = fields.values().iterator().next();
            throw ApiException.validation("INVALID_CLINICAL_DATA", firstMessage, fields);
        }
    }

    private static void checkRange(Map<String, String> fields, String field, String raw,
                                   double min, double max, String msg) {
        String s = blankToNull(raw);
        if (s == null) {
            return;
        }
        if (!s.matches("^\\d+([.,]\\d+)?$")) {
            fields.put(field, msg);
            return;
        }
        try {
            double val = Double.parseDouble(s.replace(',', '.'));
            if (!Double.isFinite(val) || val < min || val > max) {
                fields.put(field, msg);
            }
        } catch (NumberFormatException e) {
            fields.put(field, msg);
        }
    }

    private String serializeVitals(VitalSignsInput v) {
        if (v == null) {
            return null;
        }
        Map<String, String> map = new LinkedHashMap<>();
        putIfPresent(map, "bp", v.bp());
        putIfPresent(map, "pulse", normalizeDecimal(v.pulse()));
        putIfPresent(map, "temp", normalizeDecimal(v.temp()));
        putIfPresent(map, "spo2", normalizeDecimal(v.spo2()));
        putIfPresent(map, "weight", normalizeDecimal(v.weight()));
        if (map.isEmpty()) {
            return null;
        }
        try {
            return json.writeValueAsString(map);
        } catch (Exception e) {
            throw new IllegalStateException("Không lưu được sinh hiệu", e);
        }
    }

    private static String normalizeDecimal(String raw) {
        String s = blankToNull(raw);
        return s == null ? null : s.replace(',', '.');
    }

    private String serializeLabValues(List<LabValueInput> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        List<Map<String, String>> list = new ArrayList<>();
        for (LabValueInput item : values) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("code", item.code().trim());
            row.put("value", item.value().trim());
            if (blankToNull(item.unit()) != null) row.put("unit", item.unit().trim());
            if (blankToNull(item.refLow()) != null) row.put("ref_low", item.refLow().trim());
            if (blankToNull(item.refHigh()) != null) row.put("ref_high", item.refHigh().trim());
            list.add(row);
        }
        try {
            return json.writeValueAsString(list);
        } catch (Exception e) {
            throw new IllegalStateException("Không lưu được chỉ số xét nghiệm", e);
        }
    }

    private static void putIfPresent(Map<String, String> map, String key, String value) {
        String s = blankToNull(value);
        if (s != null) {
            map.put(key, s);
        }
    }

    private MedicalRecordView toRecordView(MedicalRecord mr) {
        return new MedicalRecordView(
                mr.getAppointmentId(), mr.getSymptoms(), mr.getMedicalHistory(), vitals(mr.getVitalSigns()),
                mr.getIcd10Code(), mr.getDiagnosis(), mr.getAdvice(), mr.getFollowUpDate(),
                mr.getSignedBy(), clinicTime(mr.getSignedAt()));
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
                Boolean.TRUE.equals(v.getHasFile()));
    }

    private VitalSigns vitals(String raw) {
        JsonNode n = parse(raw, "vital_signs");
        if (n == null || !n.isObject()) {
            return new VitalSigns(null, null, null, null, null);
        }
        return new VitalSigns(text(n, "bp"), text(n, "pulse"), text(n, "temp"), text(n, "spo2"), text(n, "weight"));
    }

    private List<LabValue> labValues(String raw) {
        JsonNode n = parse(raw, "result_values");
        List<LabValue> out = new ArrayList<>();
        if (n == null || !n.isArray()) {
            return out;
        }
        for (JsonNode item : n) {
            if (!item.isObject()) continue;
            String value = text(item, "value");
            String low = text(item, "ref_low");
            String high = text(item, "ref_high");
            out.add(new LabValue(text(item, "code"), value, text(item, "unit"), low, high,
                    EmrService.flag(value, low, high)));
        }
        return out;
    }

    private JsonNode parse(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return json.readTree(raw);
        } catch (Exception e) {
            log.warn("Dữ liệu JSON {} lỗi: {}", field, e.getMessage());
            return null;
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static String baseType(String contentType) {
        if (contentType == null) return "";
        int semi = contentType.indexOf(';');
        return (semi < 0 ? contentType : contentType.substring(0, semi)).trim().toLowerCase();
    }

    private static OffsetDateTime clinicTime(Instant at) {
        return at == null ? null : at.atZone(CLINIC_ZONE).toOffsetDateTime();
    }

    private static OffsetDateTime clinicTime(OffsetDateTime dt) {
        return dt == null ? null : dt.atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
