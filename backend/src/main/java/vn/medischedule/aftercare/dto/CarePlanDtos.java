package vn.medischedule.aftercare.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO kế hoạch theo dõi bệnh mạn tính (D1 / D6). */
public final class CarePlanDtos {

    private CarePlanDtos() {}

    public record ThresholdRule(
            @NotBlank(message = "Chọn chỉ số theo dõi")
            @Pattern(regexp = "BP_SYS|BP_DIA|GLUCOSE|WEIGHT", message = "Chỉ số phải là BP_SYS, BP_DIA, GLUCOSE hoặc WEIGHT")
            String metric,
            @NotNull(message = "Nhập ngưỡng cảnh báo") BigDecimal warn,
            @NotNull(message = "Nhập ngưỡng nguy hiểm") BigDecimal critical) {}

    public record CreateCarePlanRequest(
            @NotBlank(message = "Nhập mã ICD-10") @Size(max = 10, message = "Mã ICD-10 tối đa 10 ký tự") String icd10Code,
            @NotEmpty(message = "Chọn ít nhất 1 chỉ số theo dõi") @Valid List<ThresholdRule> thresholds,
            List<@Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Giờ nhắc dạng HH:mm") String> reminderTimes) {}

    public record CarePlanRow(Long id, Long patientId, Long doctorId, String icd10Code,
                              List<ThresholdRule> thresholds, List<String> reminderTimes,
                              String status, OffsetDateTime createdAt) {}
}
