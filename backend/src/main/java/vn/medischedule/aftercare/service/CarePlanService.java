package vn.medischedule.aftercare.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.aftercare.domain.CarePlan;
import vn.medischedule.aftercare.dto.CarePlanDtos.CarePlanRow;
import vn.medischedule.aftercare.dto.CarePlanDtos.CreateCarePlanRequest;
import vn.medischedule.aftercare.dto.CarePlanDtos.ThresholdRule;
import vn.medischedule.aftercare.repository.CarePlanRepository;
import vn.medischedule.common.exception.ApiException;

import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Kế hoạch theo dõi bệnh mạn tính (khởi tạo khi khám bệnh D1; giám sát thuộc D6). */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CarePlanService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final CarePlanRepository plans;
    private final ObjectMapper json;

    public CarePlanRow createForDoctor(Long patientId, Long doctorStaffId, CreateCarePlanRequest req) {
        if (patientId == null || doctorStaffId == null) {
            throw ApiException.badRequest("CARE_PLAN_INVALID", "Thiếu thông tin bệnh nhân hoặc bác sĩ");
        }
        Set<String> seenMetrics = new HashSet<>();
        for (ThresholdRule t : req.thresholds()) {
            if (!seenMetrics.add(t.metric())) {
                throw ApiException.badRequest("DUPLICATE_METRIC", "Chỉ số " + t.metric() + " bị trùng trong kế hoạch");
            }
            if (t.warn().compareTo(t.critical()) > 0) {
                throw ApiException.badRequest("INVALID_THRESHOLD",
                        "Ngưỡng cảnh báo không được lớn hơn ngưỡng nguy hiểm (" + t.metric() + ")");
            }
        }
        List<String> reminders = req.reminderTimes() == null ? List.of() : req.reminderTimes().stream()
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .sorted()
                .toList();

        CarePlan cp = new CarePlan();
        cp.setPatientId(patientId);
        cp.setDoctorId(doctorStaffId);
        cp.setIcd10Code(req.icd10Code().trim().toUpperCase());
        try {
            cp.setThresholds(json.writeValueAsString(req.thresholds()));
            cp.setReminderTimes(json.writeValueAsString(reminders));
        } catch (Exception e) {
            throw new IllegalStateException("Không lưu được cấu hình kế hoạch theo dõi", e);
        }
        cp.setStatus(CarePlan.Status.ACTIVE);
        return toRow(plans.save(cp));
    }

    @Transactional(readOnly = true)
    public List<CarePlanRow> byPatient(Long patientId) {
        return plans.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(this::toRow).toList();
    }

    private CarePlanRow toRow(CarePlan cp) {
        List<ThresholdRule> thresholds = parse(cp.getThresholds(), new TypeReference<>() {});
        List<String> reminders = parse(cp.getReminderTimes(), new TypeReference<>() {});
        return new CarePlanRow(cp.getId(), cp.getPatientId(), cp.getDoctorId(), cp.getIcd10Code(),
                thresholds, reminders, cp.getStatus().name(),
                cp.getCreatedAt() == null ? null : cp.getCreatedAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime());
    }

    private <T> List<T> parse(String raw, TypeReference<List<T>> type) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            return json.readValue(raw, type);
        } catch (Exception e) {
            log.warn("Dữ liệu JSON CarePlan lỗi: {}", e.getMessage());
            return List.of();
        }
    }
}
