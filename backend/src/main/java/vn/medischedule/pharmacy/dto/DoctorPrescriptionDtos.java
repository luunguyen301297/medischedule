package vn.medischedule.pharmacy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO kê đơn điện tử, kiểm tra dị ứng/tương tác và duyệt thuốc thay thế (D2). */
public final class DoctorPrescriptionDtos {

    private DoctorPrescriptionDtos() {}

    public record PrescriptionItemInput(
            @NotNull(message = "Chọn thuốc") Long drugId,
            @Min(value = 1, message = "Số lượng phải lớn hơn 0") int quantity,
            @NotBlank(message = "Nhập liều dùng")
            @Size(max = 100, message = "Liều dùng tối đa 100 ký tự") String dosage,
            @Min(value = 1, message = "Số ngày dùng phải lớn hơn 0") short days) {}

    public record SavePrescriptionRequest(
            @NotNull(message = "Danh sách thuốc không hợp lệ")
            @Valid List<PrescriptionItemInput> items) {}

    public record SignPrescriptionRequest(
            @Size(max = 500, message = "Lý do xác nhận lâm sàng tối đa 500 ký tự") String overrideReason) {}

    public record SafetyWarning(String type, Long drugId, String drugName, String activeIngredient, String message) {}

    public record DoctorPrescriptionItemView(
            Long id, Long drugId, String drugName, String activeIngredient, String unit,
            int quantity, String dosage, short days,
            Long substituteDrugId, String substituteDrugName, String substituteStatus,
            String substituteNote, OffsetDateTime substituteDecidedAt) {}

    public record DoctorPrescriptionView(
            Long id, Long appointmentId, String nationalRxCode, String status,
            OffsetDateTime signedAt, OffsetDateTime dispensedAt, String allergyOverrideReason,
            List<DoctorPrescriptionItemView> items, List<SafetyWarning> warnings) {}

    public record HistoricalPrescription(
            Long id, Long appointmentId, LocalDate visitDate, String doctorName,
            String nationalRxCode, String status, OffsetDateTime signedAt,
            List<DoctorPrescriptionItemView> items) {}

    public record SubstituteApprovalItem(
            Long itemId, Long prescriptionId, Long appointmentId, String nationalRxCode, String prescriptionStatus,
            Long patientId, String patientCode, String patientName, String allergyNote,
            Long doctorUserId, String doctorName,
            Long drugId, String drugName, String activeIngredient, String unit,
            int quantity, String dosage, short days,
            Long substituteDrugId, String substituteDrugName, String substituteActiveIngredient, String substituteUnit,
            String substituteStatus, String substituteNote, OffsetDateTime substituteDecidedAt) {}

    public record SubstituteDecisionRequest(
            boolean approve,
            @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {}
}
