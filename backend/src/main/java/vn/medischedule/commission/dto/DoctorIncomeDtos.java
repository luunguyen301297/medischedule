package vn.medischedule.commission.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** DTO Thu nhập, hoa hồng & thưởng bác sĩ (D7). */
public final class DoctorIncomeDtos {

    private DoctorIncomeDtos() {}

    public record PolicySummary(
            Long id,
            LocalDate effectiveFrom,
            BigDecimal perVisitAmount,
            BigDecimal consultPercent,
            BigDecimal designationBonus) {}

    public record IncomeVisitItem(
            Long appointmentId,
            String bookingCode,
            LocalDate visitDate,
            String patientName,
            String specialtyName,
            boolean designated,
            BigDecimal consultFee,
            BigDecimal perVisitEarned,
            BigDecimal consultEarned,
            BigDecimal designationEarned,
            BigDecimal totalEarned) {}

    public record DoctorIncomeResponse(
            String month,
            String status,
            PolicySummary policy,
            int visitCount,
            int designatedCount,
            BigDecimal totalAmount,
            String disputeStatus,
            String disputeNote,
            List<IncomeVisitItem> items) {}

    public record DisputeRequest(
            @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}$", message = "Tháng định dạng YYYY-MM") String month,
            @NotBlank(message = "Nhập nội dung yêu cầu đối soát")
            @Size(max = 1000) String note) {}
}
