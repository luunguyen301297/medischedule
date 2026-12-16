package vn.medischedule.aftercare.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.medischedule.aftercare.dto.CarePlanDtos.ThresholdRule;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO Giám sát bệnh nhân mạn tính (D6). */
public final class DoctorChronicDtos {

    private DoctorChronicDtos() {}

    public record ChronicPlanSummary(
            Long id,
            Long patientId,
            String patientCode,
            String patientName,
            String phone,
            String icd10Code,
            List<ThresholdRule> thresholds,
            List<String> reminderTimes,
            String status,
            long unhandledAlertCount,
            OffsetDateTime createdAt) {}

    public record MeasurementItem(
            Long id,
            String metric,
            BigDecimal value,
            OffsetDateTime measuredAt,
            String alertLevel,
            OffsetDateTime alertHandledAt,
            String alertAction,
            String alertNote) {}

    public record ChronicPlanDetail(
            ChronicPlanSummary plan,
            List<MeasurementItem> measurements) {}

    public record RecordMeasurementRequest(
            @NotBlank @Pattern(regexp = "BP_SYS|BP_DIA|GLUCOSE|WEIGHT") String metric,
            @NotNull @DecimalMin("0.1") @DecimalMax("9999.0") BigDecimal value,
            OffsetDateTime measuredAt) {}

    public record HandleAlertRequest(
            @NotBlank @Pattern(regexp = "CONTACTED|FOLLOW_UP_BOOKED") String alertAction,
            @NotBlank(message = "Nhập ghi chú xử lý cảnh báo")
            @Size(max = 500) String alertNote) {}

    public record UpdateCarePlanRequest(
            @NotEmpty(message = "Chọn ít nhất 1 chỉ số theo dõi") @Valid List<ThresholdRule> thresholds,
            List<@Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$") String> reminderTimes,
            @NotBlank @Pattern(regexp = "ACTIVE|ENDED") String status) {}
}
