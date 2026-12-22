package vn.medischedule.emr.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.domain.LabOrder;
import vn.medischedule.emr.dto.DoctorEmrDtos.LabResultRequest;
import vn.medischedule.emr.dto.EmrDtos.LabValue;
import vn.medischedule.emr.dto.LabTechDtos.LabTechOrderRow;
import vn.medischedule.emr.repository.LabOrderRepository;
import vn.medischedule.emr.repository.LabOrderRepository.LabTechOrderView;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.storage.service.StorageService;
import vn.medischedule.storage.service.StorageService.StoredObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Nghiệp vụ tiếp nhận chỉ định và trả kết quả xét nghiệm (LAB_TECH / ADMIN). */
@Service
@RequiredArgsConstructor
@Transactional
public class LabTechService {

    private static final java.util.Map<String, String> ALLOWED_LAB_TYPES = java.util.Map.of(
            "image/png", ".png",
            "image/jpeg", ".jpg",
            "image/webp", ".webp",
            "application/pdf", ".pdf");
    private static final long MAX_LAB_BYTES = 10L * 1024 * 1024;
    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final LabOrderRepository labOrders;
    private final StorageService storage;
    private final ObjectMapper json;

    @Autowired(required = false)
    private NotificationService notifications;

    @Transactional(readOnly = true)
    public List<LabTechOrderRow> listOrders(LocalDate date, String status, String q) {
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        String term = q == null ? "" : q.trim();
        String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return labOrders.searchForLabTech(date, st, term, like).stream()
                .map(this::toRow)
                .toList();
    }

    public LabTechOrderRow receiveOrder(Long userId, Long orderId) {
        LabOrder lo = requireOrder(orderId);
        if (lo.getStatus() == LabOrder.Status.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "LAB_ORDER_CANCELLED", "Phiếu xét nghiệm đã bị hủy");
        }
        if (lo.getStatus() == LabOrder.Status.DONE) {
            throw new ApiException(HttpStatus.CONFLICT, "LAB_ORDER_DONE", "Phiếu xét nghiệm đã có kết quả");
        }
        if (lo.getStatus() == LabOrder.Status.ORDERED) {
            lo.setStatus(LabOrder.Status.IN_PROGRESS);
            lo.setReceivedAt(OffsetDateTime.now(CLINIC_ZONE));
            lo.setPerformedBy(userId);
        }
        return findRow(orderId);
    }

    public LabTechOrderRow submitResult(Long userId, Long orderId, LabResultRequest req) {
        LabOrder lo = requireOrder(orderId);
        if (lo.getStatus() == LabOrder.Status.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "LAB_ORDER_CANCELLED", "Phiếu xét nghiệm đã bị hủy");
        }
        lo.setResultText(req.resultText() == null || req.resultText().isBlank() ? null : req.resultText().trim());
        try {
            lo.setResultValues(req.values() == null ? null : json.writeValueAsString(req.values()));
        } catch (Exception e) {
            throw new IllegalStateException("Không lưu được chỉ số xét nghiệm", e);
        }
        if (lo.getReceivedAt() == null) {
            lo.setReceivedAt(OffsetDateTime.now(CLINIC_ZONE));
        }
        lo.setStatus(LabOrder.Status.DONE);
        lo.setResultAt(OffsetDateTime.now(CLINIC_ZONE));
        lo.setPerformedBy(userId);
        LabTechOrderRow saved = findRow(orderId);
        notifyDoctorLabReady(saved, userId);
        return saved;
    }

    public LabTechOrderRow uploadResultFile(Long userId, Long orderId, MultipartFile file) {
        LabOrder lo = requireOrder(orderId);
        if (lo.getStatus() == LabOrder.Status.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "LAB_ORDER_CANCELLED", "Phiếu xét nghiệm đã bị hủy");
        }
        String key = storage.uploadPrivate(file, "lab", ALLOWED_LAB_TYPES, MAX_LAB_BYTES,
                ApiException.badRequest("FILE_TYPE_INVALID", "Chỉ nhận tệp ảnh PNG/JPG/WEBP hoặc PDF"),
                ApiException.badRequest("FILE_TOO_LARGE", "Tệp kết quả tối đa 10 MB"));
        lo.setResultFileKey(key);
        if (lo.getReceivedAt() == null) {
            lo.setReceivedAt(OffsetDateTime.now(CLINIC_ZONE));
        }
        lo.setStatus(LabOrder.Status.DONE);
        lo.setResultAt(OffsetDateTime.now(CLINIC_ZONE));
        lo.setPerformedBy(userId);
        LabTechOrderRow saved = findRow(orderId);
        notifyDoctorLabReady(saved, userId);
        return saved;
    }

    private void notifyDoctorLabReady(LabTechOrderRow row, Long staffUserId) {
        if (notifications == null || row == null) {
            return;
        }
        labOrders.findDoctorUserIdByOrderId(row.id()).ifPresent(doctorUserId -> {
            String patientLabel = row.patientName() != null ? row.patientName() : "bệnh nhân";
            String serviceLabel = row.serviceName() != null ? row.serviceName() : "cận lâm sàng";
            String content = "Đã có kết quả %s cho %s (mã %s)."
                    .formatted(serviceLabel, patientLabel, row.bookingCode());
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("orderId", row.id());
            payload.put("appointmentId", row.appointmentId());
            payload.put("bookingCode", row.bookingCode());
            payload.put("route", "/doctor");
            notifications.sendInAppSafe(doctorUserId, Notification.Type.LAB_RESULT_READY, row.id(),
                    content, payload, staffUserId);
        });
    }

    @Transactional(readOnly = true)
    public StoredObject downloadFile(Long orderId) {
        LabOrder lo = requireOrder(orderId);
        if (lo.getResultFileKey() == null || lo.getResultFileKey().isBlank()) {
            throw ApiException.notFound("LAB_FILE_NOT_FOUND", "Phiếu này chưa có tệp kết quả đính kèm");
        }
        return storage.read(lo.getResultFileKey());
    }

    private LabOrder requireOrder(Long id) {
        return labOrders.findById(id)
                .orElseThrow(() -> ApiException.notFound("LAB_ORDER_NOT_FOUND", "Phiếu xét nghiệm không tồn tại"));
    }

    private LabTechOrderRow findRow(Long orderId) {
        return labOrders.searchForLabTech(null, "", "", "%%").stream()
                .filter(v -> v.getId().equals(orderId))
                .findFirst()
                .map(this::toRow)
                .orElseThrow(() -> ApiException.notFound("LAB_ORDER_NOT_FOUND", "Phiếu xét nghiệm không tồn tại"));
    }

    private LabTechOrderRow toRow(LabTechOrderView v) {
        List<LabValue> vals = List.of();
        if (v.getResultValues() != null && !v.getResultValues().isBlank()) {
            try {
                vals = json.readValue(v.getResultValues(), new TypeReference<>() {});
            } catch (Exception ignored) {
                // ignore malformed legacy json
            }
        }
        return new LabTechOrderRow(
                v.getId(),
                v.getAppointmentId(),
                v.getBookingCode(),
                v.getVisitDate(),
                v.getPatientCode(),
                v.getPatientName(),
                v.getDoctorName(),
                v.getServiceName(),
                v.getStatus(),
                v.getResultText(),
                vals,
                Boolean.TRUE.equals(v.getHasFile()),
                toClinicTime(v.getReceivedAt()),
                toClinicTime(v.getResultAt()));
    }

    private static OffsetDateTime toClinicTime(Instant at) {
        return at == null ? null : at.atZone(CLINIC_ZONE).toOffsetDateTime();
    }
}
