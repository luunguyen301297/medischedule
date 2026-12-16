package vn.medischedule.aftercare.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.aftercare.domain.CarePlan;
import vn.medischedule.aftercare.domain.HealthMeasurement;
import vn.medischedule.aftercare.dto.CarePlanDtos.ThresholdRule;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.ChronicPlanDetail;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.ChronicPlanSummary;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.HandleAlertRequest;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.MeasurementItem;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.RecordMeasurementRequest;
import vn.medischedule.aftercare.dto.DoctorChronicDtos.UpdateCarePlanRequest;
import vn.medischedule.aftercare.repository.CarePlanRepository;
import vn.medischedule.aftercare.repository.HealthMeasurementRepository;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.service.PatientService;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Giám sát bệnh nhân mạn tính, biểu đồ chỉ số, xử lý cảnh báo & điều chỉnh kế hoạch (D6). */
@Service
@RequiredArgsConstructor
@Transactional
public class DoctorChronicService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final CarePlanRepository plans;
    private final HealthMeasurementRepository measurements;
    private final ClinicCatalogService catalog;
    private final PatientService patients;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public List<ChronicPlanSummary> listMyPlans(Long userId, String status) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        List<CarePlan> list;
        if (status == null || status.isBlank()) {
            list = plans.findByDoctorIdOrderByCreatedAtDesc(doc.staffId());
        } else {
            CarePlan.Status st;
            try {
                st = CarePlan.Status.valueOf(status.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("STATUS_INVALID", "Trạng thái kế hoạch không hợp lệ");
            }
            list = plans.findByDoctorIdAndStatusOrderByCreatedAtDesc(doc.staffId(), st);
        }
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> unhandled = measurements.countUnhandledByPlanIds(list.stream().map(CarePlan::getId).toList())
                .stream().collect(Collectors.toMap(
                        HealthMeasurementRepository.UnhandledAlertCountView::getCarePlanId,
                        HealthMeasurementRepository.UnhandledAlertCountView::getUnhandledCount));

        return list.stream()
                .map(cp -> toSummary(cp, unhandled.getOrDefault(cp.getId(), 0L)))
                .sorted(Comparator.comparingLong(ChronicPlanSummary::unhandledAlertCount).reversed()
                        .thenComparing(ChronicPlanSummary::createdAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ChronicPlanDetail detail(Long userId, Long planId, String metric) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        CarePlan cp = requireOwnedPlan(doc.staffId(), planId);
        List<HealthMeasurement> rows;
        if (metric == null || metric.isBlank()) {
            rows = measurements.findByCarePlanIdOrderByMeasuredAtAsc(planId);
        } else {
            HealthMeasurement.Metric m;
            try {
                m = HealthMeasurement.Metric.valueOf(metric.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("METRIC_INVALID", "Loại chỉ số không hợp lệ");
            }
            rows = measurements.findByCarePlanIdAndMetricOrderByMeasuredAtAsc(planId, m);
        }
        long unhandled = rows.stream().filter(r -> r.getAlertLevel() != null && r.getAlertHandledAt() == null).count();
        return new ChronicPlanDetail(toSummary(cp, unhandled), rows.stream().map(DoctorChronicService::toItem).toList());
    }

    public MeasurementItem recordMeasurement(Long userId, Long planId, RecordMeasurementRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        CarePlan cp = requireOwnedPlan(doc.staffId(), planId);
        if (cp.getStatus() != CarePlan.Status.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "CARE_PLAN_ENDED", "Kế hoạch theo dõi đã kết thúc");
        }
        HealthMeasurement.Metric metric = HealthMeasurement.Metric.valueOf(req.metric());
        List<ThresholdRule> thresholds = parse(cp.getThresholds(), new TypeReference<>() {});
        HealthMeasurement.AlertLevel level = evaluateAlert(thresholds, metric.name(), req.value());

        HealthMeasurement hm = new HealthMeasurement();
        hm.setCarePlan(cp);
        hm.setMetric(metric);
        hm.setValue(req.value());
        hm.setMeasuredAt(req.measuredAt() != null ? req.measuredAt() : OffsetDateTime.now(CLINIC_ZONE));
        hm.setAlertLevel(level);
        return toItem(measurements.save(hm));
    }

    public MeasurementItem handleAlert(Long userId, Long measurementId, HandleAlertRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        HealthMeasurement hm = measurements.findById(measurementId)
                .orElseThrow(() -> ApiException.notFound("MEASUREMENT_NOT_FOUND", "Bản ghi chỉ số không tồn tại"));
        if (!doc.staffId().equals(hm.getCarePlan().getDoctorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không phụ trách kế hoạch theo dõi này");
        }
        if (hm.getAlertLevel() == null) {
            throw ApiException.badRequest("NO_ALERT", "Chỉ số này ở mức bình thường, không có cảnh báo cần xử lý");
        }
        if (hm.getAlertHandledAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ALERT_ALREADY_HANDLED", "Cảnh báo này đã được xử lý trước đó");
        }
        hm.setAlertAction(HealthMeasurement.AlertAction.valueOf(req.alertAction()));
        hm.setAlertNote(req.alertNote().trim());
        hm.setAlertHandledBy(doc.staffId());
        hm.setAlertHandledAt(OffsetDateTime.now(CLINIC_ZONE));
        return toItem(hm);
    }

    public ChronicPlanSummary updatePlan(Long userId, Long planId, UpdateCarePlanRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        CarePlan cp = requireOwnedPlan(doc.staffId(), planId);
        Set<String> seen = new HashSet<>();
        for (ThresholdRule t : req.thresholds()) {
            if (!seen.add(t.metric())) {
                throw ApiException.badRequest("DUPLICATE_METRIC", "Chỉ số " + t.metric() + " bị trùng");
            }
            if (t.warn().compareTo(t.critical()) > 0) {
                throw ApiException.badRequest("INVALID_THRESHOLD",
                        "Ngưỡng cảnh báo không được lớn hơn ngưỡng nguy hiểm (" + t.metric() + ")");
            }
        }
        List<String> reminders = req.reminderTimes() == null ? List.of() : req.reminderTimes().stream()
                .filter(s -> s != null && !s.isBlank()).distinct().sorted().toList();
        try {
            cp.setThresholds(json.writeValueAsString(req.thresholds()));
            cp.setReminderTimes(json.writeValueAsString(reminders));
        } catch (Exception e) {
            throw new IllegalStateException("Không lưu được cấu hình kế hoạch", e);
        }
        cp.setStatus(CarePlan.Status.valueOf(req.status()));
        long unhandled = measurements.countUnhandledByPlanIds(List.of(cp.getId())).stream()
                .mapToLong(HealthMeasurementRepository.UnhandledAlertCountView::getUnhandledCount).sum();
        return toSummary(cp, unhandled);
    }

    private CarePlan requireOwnedPlan(Long doctorStaffId, Long planId) {
        CarePlan cp = plans.findById(planId)
                .orElseThrow(() -> ApiException.notFound("CARE_PLAN_NOT_FOUND", "Kế hoạch theo dõi không tồn tại"));
        if (!doctorStaffId.equals(cp.getDoctorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không phụ trách kế hoạch theo dõi này");
        }
        return cp;
    }

    private static HealthMeasurement.AlertLevel evaluateAlert(List<ThresholdRule> rules, String metric, BigDecimal val) {
        for (ThresholdRule r : rules) {
            if (r.metric().equals(metric)) {
                if (val.compareTo(r.critical()) >= 0) return HealthMeasurement.AlertLevel.CRITICAL;
                if (val.compareTo(r.warn()) >= 0) return HealthMeasurement.AlertLevel.WARNING;
                return null;
            }
        }
        return null;
    }

    private ChronicPlanSummary toSummary(CarePlan cp, long unhandled) {
        PatientLite pt = patients.requireActive(cp.getPatientId());
        return new ChronicPlanSummary(
                cp.getId(),
                pt.id(),
                pt.patientCode(),
                pt.fullName(),
                pt.phone(),
                cp.getIcd10Code(),
                parse(cp.getThresholds(), new TypeReference<>() {}),
                parse(cp.getReminderTimes(), new TypeReference<>() {}),
                cp.getStatus().name(),
                unhandled,
                cp.getCreatedAt() == null ? null : cp.getCreatedAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime());
    }

    private static MeasurementItem toItem(HealthMeasurement m) {
        return new MeasurementItem(
                m.getId(),
                m.getMetric().name(),
                m.getValue(),
                m.getMeasuredAt() == null ? null : m.getMeasuredAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime(),
                m.getAlertLevel() == null ? null : m.getAlertLevel().name(),
                m.getAlertHandledAt() == null ? null : m.getAlertHandledAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime(),
                m.getAlertAction() == null ? null : m.getAlertAction().name(),
                m.getAlertNote());
    }

    private <T> List<T> parse(String raw, TypeReference<List<T>> type) {
        if (raw == null || raw.isBlank()) return List.of();
        try {
            return json.readValue(raw, type);
        } catch (Exception e) {
            return List.of();
        }
    }
}
