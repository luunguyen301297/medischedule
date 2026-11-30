package vn.medischedule.aftercare.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

/** Đánh giá lượt khám của bệnh nhân (spec visit-review). */
public final class VisitReviewDtos {

    private VisitReviewDtos() {}

    /** Body gửi đánh giá (AC-13): hai điểm 1–5 bắt buộc, nhận xét tuỳ chọn ≤ 1000 ký tự. */
    public record CreateVisitReview(
            @NotNull(message = "Thiếu lượt khám") Long appointmentId,
            @NotNull(message = "Vui lòng chọn số sao") @Min(value = 1, message = "Số sao từ 1 đến 5")
            @Max(value = 5, message = "Số sao từ 1 đến 5") Integer serviceScore,
            @NotNull(message = "Vui lòng chọn số sao") @Min(value = 1, message = "Số sao từ 1 đến 5")
            @Max(value = 5, message = "Số sao từ 1 đến 5") Integer doctorScore,
            @Size(max = 1000, message = "Nhận xét tối đa 1000 ký tự") String comment) {}

    /** Đánh giá đã gửi; createdAt theo giờ VN. Không trả patientId / doctorId cho bệnh nhân. */
    public record VisitReview(Long appointmentId, int serviceScore, int doctorScore, String comment,
                              OffsetDateTime createdAt) {}
}
