package vn.medischedule.pharmacy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.medischedule.pharmacy.domain.Prescription;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Duration;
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
            @Min(value = 1, message = "Số ngày dùng phải lớn hơn 0") short days,
            @Valid Intake intake) {
        public PrescriptionItemInput(Long drugId, int quantity, String dosage, short days) {
            this(drugId, quantity, dosage, days, null);
        }
    }

    /** Gợi ý cách uống từ bảng quy tắc; slots rỗng = bác sĩ tự chọn buổi. */
    public record IntakeSuggestion(Intake.MealRelation relation, int minutes, List<Intake.Slot> slots) {}

    /** Thuốc để kê: như danh mục kèm gợi ý cách uống (null nếu không có trong bảng). */
    public record DrugOption(Long id, String name, String activeIngredient, String unit, BigDecimal salePrice,
                             int minStock, boolean active, int availableQuantity, boolean lowStock,
                             IntakeSuggestion suggestedIntake) {}

    public record SavePrescriptionRequest(
            @NotNull(message = "Danh sách thuốc không hợp lệ")
            @Valid List<PrescriptionItemInput> items) {}

    public record SignPrescriptionRequest(
            @Size(max = 500, message = "Lý do xác nhận lâm sàng tối đa 500 ký tự") String overrideReason,
            /** Bác sĩ xác nhận ký khi AI chưa soát xong. */
            boolean confirmWithoutAi,
            /** Các cảnh báo (message) đang hiện trên màn hình; có cảnh báo chưa hiện thì từ chối ký. null = không kiểm. */
            @Size(max = 200) List<String> seenWarnings) {}

    /** status: NONE, PENDING, DONE, FAILED, STALE (đã soát nhưng ghi chú dị ứng đổi sau đó). lateFindings: AI phát hiện sau khi đơn đã ký. */
    public record AiReview(String status, boolean signedWithoutAi, List<SafetyWarning> lateFindings) {
        /** AI chết giữa chừng (khởi động lại server) thì PENDING không bao giờ xong: quá hạn này coi như lỗi. */
        static final Duration STUCK = Duration.ofMinutes(10);

        public static AiReview of(Prescription rx, OffsetDateTime now) {
            String status = rx.getAiReviewStatus() == null ? "NONE" : rx.getAiReviewStatus().name();
            if (rx.getAiReviewStatus() == Prescription.AiReviewStatus.PENDING
                    && (rx.getAiReviewRequestedAt() == null || rx.getAiReviewRequestedAt().plus(STUCK).isBefore(now))) {
                status = "FAILED";
            }
            boolean late = rx.isSignedWithoutAi() && status.equals("DONE") && rx.getAiReviewFindings() != null;
            // Phát hiện đã hiện lúc ký thì không phải "sau khi ký"
            List<SafetyWarning> seen = rx.getSignedWarnings() == null ? List.of() : rx.getSignedWarnings();
            return new AiReview(status, rx.isSignedWithoutAi(),
                    late ? rx.getAiReviewFindings().stream().filter(w -> !seen.contains(w)).toList() : List.of());
        }
    }

    /** Dữ liệu gửi AI soát đơn: không có họ tên, SĐT, CCCD, địa chỉ, mã bệnh nhân. */
    public record ReviewInput(Long appointmentId, Integer age, String gender, String allergyNote, List<ReviewDrug> drugs,
                              List<String> currentMedications, List<String> knownWarnings) {}

    public record ReviewDrug(Long id, String name, String activeIngredient, String unit, int quantity, String dosage,
                             short days, String intake) {}

    /** type: ALLERGY, DUPLICATE_INGREDIENT, INTERACTION, OVERDOSE (quy tắc) hoặc AI (AI gợi ý, drugId có thể null). */
    public record SafetyWarning(String type, Long drugId, String drugName, String activeIngredient, String message) {}

    public record DoctorPrescriptionItemView(
            Long id, Long drugId, String drugName, String activeIngredient, String unit,
            int quantity, String dosage, short days,
            Long substituteDrugId, String substituteDrugName, String substituteStatus,
            String substituteNote, OffsetDateTime substituteDecidedAt, Intake intake, String intakeText) {}

    public record DoctorPrescriptionView(
            Long id, Long appointmentId, String nationalRxCode, String status,
            OffsetDateTime signedAt, OffsetDateTime dispensedAt, String allergyOverrideReason,
            List<DoctorPrescriptionItemView> items, List<SafetyWarning> warnings, AiReview aiReview) {}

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
