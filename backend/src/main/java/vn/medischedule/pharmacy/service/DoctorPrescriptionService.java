package vn.medischedule.pharmacy.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.domain.RoleCode;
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
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.DoctorPrescriptionItemView;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.DoctorPrescriptionView;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.HistoricalPrescription;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.PrescriptionItemInput;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SavePrescriptionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SignPrescriptionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SubstituteApprovalItem;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SubstituteDecisionRequest;
import vn.medischedule.pharmacy.dto.PharmacyDtos.DrugRow;
import vn.medischedule.pharmacy.repository.DrugRepository;
import vn.medischedule.pharmacy.repository.PrescriptionItemRepository;
import vn.medischedule.pharmacy.repository.PrescriptionItemRepository.SubstitutionView;
import vn.medischedule.pharmacy.repository.PrescriptionRepository;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Kê đơn điện tử dành cho Bác sĩ (D2): lưu/xóa nháp, kiểm tra dị ứng/trùng hoạt chất, sao chép đơn cũ (O(1) SQL),
 * ký số đơn thuốc (cấp mã đơn liên thông) và duyệt/từ chối đề xuất thuốc thay thế từ dược sĩ.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DoctorPrescriptionService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter RX_DATE = DateTimeFormatter.ofPattern("yyMMdd");

    private final PrescriptionRepository prescriptions;
    private final PrescriptionItemRepository items;
    private final DrugRepository drugs;
    private final DoctorQueueService visits;
    private final PatientService patients;
    private final ClinicCatalogService catalog;
    private final PharmacyService pharmacy;
    private final AuthService auth;

    Clock clock = Clock.system(CLINIC_ZONE);

    @Transactional(readOnly = true)
    public List<DrugRow> listActiveDrugs(Long userId, String q) {
        if (!RoleCode.ADMIN.equals(auth.get(userId).role())) {
            catalog.requireDoctorStaff(userId);
        }
        return pharmacy.listDrugs(q, true);
    }

    @Transactional(readOnly = true)
    public Optional<DoctorPrescriptionView> forDoctorVisit(Long appointmentId, String allergyNote) {
        return prescriptions.findByAppointmentId(appointmentId)
                .map(rx -> toView(rx, prescriptions.findItems(rx.getId()), allergyNote));
    }

    @Transactional(readOnly = true)
    public boolean hasUnsignedDraftWithItems(Long appointmentId) {
        return prescriptions.findByAppointmentId(appointmentId)
                .filter(rx -> rx.getStatus() == Prescription.Status.DRAFT)
                .map(rx -> !prescriptions.findItems(rx.getId()).isEmpty())
                .orElse(false);
    }

    public DoctorPrescriptionView saveDraft(Long doctorUserId, Long appointmentId, SavePrescriptionRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        // Khóa dòng Appointment cha trước để chặn đua tạo mới đơn 1-1 khi click đúp
        DoctorVisitContext visit = visits.lockOwnedInProgress(doc.staffId(), appointmentId);
        PatientProfile patient = patients.requireActiveProfile(visit.patientId());

        if (req.items().isEmpty()) {
            Optional<Prescription> existing = prescriptions.lockByAppointmentId(appointmentId);
            if (existing.isEmpty()) {
                return new DoctorPrescriptionView(null, appointmentId, null, Prescription.Status.DRAFT.name(),
                        null, null, null, List.of(), List.of());
            }
            Prescription rx = existing.get();
            if (rx.getStatus() != Prescription.Status.DRAFT) {
                throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_LOCKED",
                        "Đơn thuốc đã được ký hoặc cấp phát, không thể sửa");
            }
            items.deleteByPrescriptionId(rx.getId());
            items.flush();
            return toView(rx, List.of(), patient.allergyNote());
        }

        Prescription rx = lockOrCreateDraft(appointmentId);
        if (rx.getStatus() != Prescription.Status.DRAFT) {
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_LOCKED",
                    "Đơn thuốc đã được ký hoặc cấp phát, không thể sửa");
        }
        Map<Long, Drug> drugMap = drugs.findAllById(
                req.items().stream().map(PrescriptionItemInput::drugId).distinct().toList())
                .stream().collect(Collectors.toMap(Drug::getId, Function.identity()));

        List<PrescriptionItem> newItems = new ArrayList<>();
        for (PrescriptionItemInput in : req.items()) {
            Drug d = drugMap.get(in.drugId());
            if (d == null || !d.isActive()) {
                throw ApiException.badRequest("DRUG_UNAVAILABLE", "Thuốc không tồn tại hoặc đã ngừng kinh doanh");
            }
            PrescriptionItem item = new PrescriptionItem();
            item.setPrescription(rx);
            item.setDrug(d);
            item.setQuantity(in.quantity());
            item.setDosage(in.dosage().trim());
            item.setDays(in.days());
            newItems.add(item);
        }
        items.deleteByPrescriptionId(rx.getId());
        items.flush();
        items.saveAll(newItems);
        return toView(rx, newItems, patient.allergyNote());
    }

    public void clearDraft(Long doctorUserId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        visits.lockOwnedInProgress(doc.staffId(), appointmentId);
        prescriptions.lockByAppointmentId(appointmentId).ifPresent(rx -> {
            if (rx.getStatus() != Prescription.Status.DRAFT) {
                throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_LOCKED",
                        "Đơn thuốc đã được ký hoặc cấp phát, không thể xóa");
            }
            items.deleteByPrescriptionId(rx.getId());
            items.flush();
            prescriptions.delete(rx);
            prescriptions.flush();
        });
    }

    /** Lịch sử đơn thuốc cũ để sao chép: nạp gộp ngữ cảnh lượt khám và dòng thuốc trong O(1) SQL. */
    @Transactional(readOnly = true)
    public List<HistoricalPrescription> historyForCopy(Long doctorUserId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        DoctorVisitContext visit = visits.requireVisitContext(appointmentId);
        if (!doc.staffId().equals(visit.doctorStaffId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_APPOINTMENT",
                    "Bạn không phụ trách lượt khám này");
        }
        List<Long> doneIds = visits.doneAppointmentIdsForPatient(visit.patientId()).stream()
                .filter(id -> !id.equals(appointmentId))
                .toList();
        if (doneIds.isEmpty()) {
            return List.of();
        }
        List<Prescription> oldRx = prescriptions.findByAppointmentIdInAndStatusNotOrderBySignedAtDescIdDesc(
                doneIds, Prescription.Status.DRAFT);
        if (oldRx.isEmpty()) {
            return List.of();
        }
        List<Long> rxAppointmentIds = oldRx.stream().map(Prescription::getAppointmentId).distinct().toList();
        Map<Long, DoctorVisitContext> contextByAppt = visits.visitContextsByIds(rxAppointmentIds);
        Map<Long, List<DoctorPrescriptionItemView>> itemsByRxId = new LinkedHashMap<>();
        for (PrescriptionItem pi : prescriptions.findIssuedItemsForAppointments(rxAppointmentIds)) {
            itemsByRxId.computeIfAbsent(pi.getPrescription().getId(), k -> new ArrayList<>())
                    .add(toItemView(pi));
        }

        List<HistoricalPrescription> out = new ArrayList<>();
        for (Prescription rx : oldRx) {
            DoctorVisitContext oldVisit = contextByAppt.get(rx.getAppointmentId());
            if (oldVisit == null) {
                continue;
            }
            out.add(new HistoricalPrescription(
                    rx.getId(), rx.getAppointmentId(), oldVisit.visitDate(),
                    oldVisit.doctorName(), rx.getNationalRxCode(), rx.getStatus().name(),
                    clinicTime(rx.getSignedAt()), itemsByRxId.getOrDefault(rx.getId(), List.of())));
        }
        return out;
    }

    public DoctorPrescriptionView copyFromOld(Long doctorUserId, Long appointmentId, Long sourcePrescriptionId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        DoctorVisitContext visit = visits.lockOwnedInProgress(doc.staffId(), appointmentId);
        Prescription source = prescriptions.findById(sourcePrescriptionId)
                .orElseThrow(() -> ApiException.notFound("PRESCRIPTION_NOT_FOUND", "Không tìm thấy đơn thuốc nguồn"));
        if (source.getStatus() == Prescription.Status.DRAFT) {
            throw ApiException.badRequest("SOURCE_DRAFT", "Không thể sao chép đơn thuốc chưa ký");
        }
        DoctorVisitContext sourceVisit = visits.requireVisitContext(source.getAppointmentId());
        if (!visit.patientId().equals(sourceVisit.patientId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PATIENT_MISMATCH",
                    "Đơn thuốc nguồn không thuộc bệnh nhân này");
        }
        List<PrescriptionItemInput> activeInputs = new ArrayList<>();
        for (PrescriptionItem i : prescriptions.findItems(source.getId())) {
            Drug chosen = i.getSubstituteStatus() == PrescriptionItem.SubstituteStatus.APPROVED
                    && i.getSubstituteDrug() != null ? i.getSubstituteDrug() : i.getDrug();
            if (chosen.isActive()) {
                activeInputs.add(new PrescriptionItemInput(chosen.getId(), i.getQuantity(), i.getDosage(), i.getDays()));
            }
        }
        if (activeInputs.isEmpty()) {
            throw ApiException.badRequest("NO_ACTIVE_DRUGS", "Các thuốc trong đơn cũ đều đã ngừng kinh doanh");
        }
        return saveDraft(doctorUserId, appointmentId, new SavePrescriptionRequest(activeInputs));
    }

    public DoctorPrescriptionView signPrescription(Long doctorUserId, Long appointmentId, SignPrescriptionRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        DoctorVisitContext visit = visits.lockOwnedInProgress(doc.staffId(), appointmentId);
        PatientProfile patient = patients.requireActiveProfile(visit.patientId());

        Prescription rx = prescriptions.lockByAppointmentId(appointmentId)
                .orElseThrow(() -> ApiException.badRequest("EMPTY_PRESCRIPTION", "Chưa có đơn thuốc để ký"));
        if (rx.getStatus() != Prescription.Status.DRAFT) {
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_ALREADY_SIGNED", "Đơn thuốc đã được ký trước đó");
        }
        List<PrescriptionItem> rxItems = prescriptions.findItems(rx.getId());
        if (rxItems.isEmpty()) {
            throw ApiException.badRequest("EMPTY_PRESCRIPTION", "Đơn thuốc phải có ít nhất 1 thuốc trước khi ký");
        }
        List<SafetyWarning> warnings = checkSafety(rxItems, patient.allergyNote());
        String overrideReason = req == null ? null : blankToNull(req.overrideReason());
        if (!warnings.isEmpty() && overrideReason == null) {
            throw new ApiException(HttpStatus.CONFLICT, "ALLERGY_OR_INTERACTION_WARNING",
                    "Đơn có cảnh báo dị ứng hoặc trùng hoạt chất, vui lòng bỏ thuốc hoặc nhập lý do xác nhận lâm sàng");
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        rx.setStatus(Prescription.Status.SIGNED);
        rx.setSignedAt(now);
        rx.setAllergyOverrideReason(warnings.isEmpty() ? null : overrideReason);
        if (rx.getNationalRxCode() == null) {
            rx.setNationalRxCode("RX" + now.format(RX_DATE) + "%06d".formatted(rx.getId()));
        }
        prescriptions.saveAndFlush(rx);
        return toView(rx, rxItems, patient.allergyNote());
    }

    @Transactional(readOnly = true)
    public List<SubstituteApprovalItem> substitutions(Long userId, String status) {
        long doctorFilter;
        if (RoleCode.ADMIN.equals(auth.get(userId).role())) {
            doctorFilter = 0L;
        } else {
            doctorFilter = catalog.requireDoctorStaff(userId).userId();
        }
        String statusFilter = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        return items.findSubstitutions(doctorFilter, statusFilter).stream()
                .map(DoctorPrescriptionService::toSubstitutionItem)
                .toList();
    }

    public SubstituteApprovalItem decideSubstitution(Long doctorUserId, Long prescriptionId, Long itemId,
                                                     SubstituteDecisionRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        Prescription rx = prescriptions.lockById(prescriptionId)
                .orElseThrow(() -> ApiException.notFound("PRESCRIPTION_NOT_FOUND", "Không tìm thấy đơn thuốc"));
        if (rx.getStatus() == Prescription.Status.DISPENSED) {
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_ALREADY_DISPENSED",
                    "Đơn thuốc đã được cấp phát, không thể xử lý thay thế");
        }
        if (rx.getStatus() != Prescription.Status.SIGNED) {
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_NOT_SIGNED",
                    "Đơn thuốc chưa ở trạng thái đã ký");
        }
        DoctorVisitContext visit = visits.requireVisitContext(rx.getAppointmentId());
        if (!doc.staffId().equals(visit.doctorStaffId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_APPOINTMENT",
                    "Bạn không phải bác sĩ kê đơn của lượt khám này");
        }
        PrescriptionItem item = items.findById(itemId)
                .orElseThrow(() -> ApiException.notFound("PRESCRIPTION_ITEM_NOT_FOUND", "Không tìm thấy dòng thuốc"));
        if (!prescriptionId.equals(item.getPrescription().getId())) {
            throw ApiException.badRequest("SUBSTITUTE_NOT_ALLOWED", "Dòng thuốc không thuộc đơn được chỉ định");
        }
        if (item.getSubstituteStatus() != PrescriptionItem.SubstituteStatus.PENDING || item.getSubstituteDrug() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "SUBSTITUTE_NOT_PENDING",
                    "Đề xuất thay thế này đã được xử lý trước đó");
        }
        String note = blankToNull(req.note());
        if (!req.approve() && note == null) {
            throw ApiException.badRequest("NOTE_REQUIRED", "Vui lòng nhập lý do từ chối đề xuất thay thế");
        }
        if (req.approve()) {
            PatientProfile patient = patients.requireActiveProfile(visit.patientId());
            List<SafetyWarning> allergyWarnings = allergyWarnings(item.getSubstituteDrug(), patient.allergyNote());
            if (!allergyWarnings.isEmpty() && note == null) {
                throw new ApiException(HttpStatus.CONFLICT, "ALLERGY_WARNING",
                        "Thuốc thay thế có cảnh báo dị ứng với bệnh nhân, vui lòng nhập ghi chú xác nhận nếu vẫn duyệt");
            }
        }
        item.setSubstituteStatus(req.approve()
                ? PrescriptionItem.SubstituteStatus.APPROVED
                : PrescriptionItem.SubstituteStatus.REJECTED);
        item.setSubstituteNote(note);
        item.setSubstituteDecidedBy(doc.staffId());
        item.setSubstituteDecidedAt(OffsetDateTime.now(clock));
        items.saveAndFlush(item);

        return items.findSubstitutions(doc.userId(), "").stream()
                .filter(s -> itemId.equals(s.getItemId()))
                .findFirst()
                .map(DoctorPrescriptionService::toSubstitutionItem)
                .orElseThrow();
    }

    // ---------- Kiểm tra an toàn dị ứng & trùng hoạt chất ----------

    static List<SafetyWarning> checkSafety(List<PrescriptionItem> rxItems, String allergyNote) {
        List<SafetyWarning> warnings = new ArrayList<>();
        Map<String, List<PrescriptionItem>> byIngredient = new LinkedHashMap<>();

        for (PrescriptionItem item : rxItems) {
            Drug d = item.getDrug();
            warnings.addAll(allergyWarnings(d, allergyNote));
            String ing = normalize(d.getActiveIngredient());
            if (ing.length() >= 3) {
                byIngredient.computeIfAbsent(ing, k -> new ArrayList<>()).add(item);
            }
        }
        for (List<PrescriptionItem> group : byIngredient.values()) {
            if (group.size() > 1) {
                for (PrescriptionItem item : group) {
                    Drug d = item.getDrug();
                    warnings.add(new SafetyWarning(
                            "DUPLICATE_INGREDIENT", d.getId(), d.getName(), d.getActiveIngredient(),
                            "Trùng hoạt chất \"" + d.getActiveIngredient() + "\" với thuốc khác trong đơn"));
                }
            }
        }
        return warnings;
    }

    static List<SafetyWarning> allergyWarnings(Drug d, String allergyNote) {
        if (allergyNote == null || allergyNote.isBlank()) {
            return List.of();
        }
        String normName = normalize(d.getName());
        String normIng = normalize(d.getActiveIngredient());
        List<SafetyWarning> out = new ArrayList<>();
        for (String rawToken : allergyNote.split("[,;\n/|]+")) {
            String token = normalize(rawToken);
            if (token.length() < 3) {
                continue;
            }
            boolean matchName = normName.contains(token) || (normName.length() >= 3 && token.contains(normName));
            boolean matchIng = normIng.contains(token) || (normIng.length() >= 3 && token.contains(normIng));
            if (matchName || matchIng) {
                out.add(new SafetyWarning(
                        "ALLERGY", d.getId(), d.getName(), d.getActiveIngredient(),
                        "Nguy cơ dị ứng với ghi chú \"" + rawToken.trim() + "\" (thuốc " + d.getName()
                                + ", hoạt chất " + d.getActiveIngredient() + ")"));
                break;
            }
        }
        return out;
    }

    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private Prescription lockOrCreateDraft(Long appointmentId) {
        return prescriptions.lockByAppointmentId(appointmentId).orElseGet(() -> {
            Prescription p = new Prescription();
            p.setAppointmentId(appointmentId);
            p.setStatus(Prescription.Status.DRAFT);
            return prescriptions.saveAndFlush(p);
        });
    }

    private DoctorPrescriptionView toView(Prescription rx, List<PrescriptionItem> rxItems, String allergyNote) {
        List<SafetyWarning> warnings = checkSafety(rxItems, allergyNote);
        return new DoctorPrescriptionView(
                rx.getId(), rx.getAppointmentId(), rx.getNationalRxCode(), rx.getStatus().name(),
                clinicTime(rx.getSignedAt()), clinicTime(rx.getDispensedAt()), rx.getAllergyOverrideReason(),
                rxItems.stream().map(DoctorPrescriptionService::toItemView).toList(), warnings);
    }

    private static DoctorPrescriptionItemView toItemView(PrescriptionItem i) {
        return new DoctorPrescriptionItemView(
                i.getId(), i.getDrug().getId(), i.getDrug().getName(),
                i.getDrug().getActiveIngredient(), i.getDrug().getUnit(),
                i.getQuantity(), i.getDosage(), i.getDays(),
                i.getSubstituteDrug() == null ? null : i.getSubstituteDrug().getId(),
                i.getSubstituteDrug() == null ? null : i.getSubstituteDrug().getName(),
                i.getSubstituteStatus() == null ? null : i.getSubstituteStatus().name(),
                i.getSubstituteNote(), clinicTime(i.getSubstituteDecidedAt()));
    }

    private static SubstituteApprovalItem toSubstitutionItem(SubstitutionView s) {
        return new SubstituteApprovalItem(
                s.getItemId(), s.getPrescriptionId(), s.getAppointmentId(), s.getNationalRxCode(),
                s.getPrescriptionStatus(), s.getPatientId(), s.getPatientCode(), s.getPatientName(),
                s.getAllergyNote(), s.getDoctorUserId(), s.getDoctorName(),
                s.getDrugId(), s.getDrugName(), s.getActiveIngredient(), s.getUnit(),
                s.getQuantity() == null ? 0 : s.getQuantity(), s.getDosage(),
                s.getDays() == null ? 0 : s.getDays(),
                s.getSubstituteDrugId(), s.getSubstituteDrugName(), s.getSubstituteActiveIngredient(),
                s.getSubstituteUnit(), s.getSubstituteStatus(), s.getSubstituteNote(),
                clinicTime(s.getSubstituteDecidedAt()));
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
