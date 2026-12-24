package vn.medischedule.pharmacy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.medischedule.pharmacy.domain.Drug;

import java.math.BigDecimal;
import java.time.LocalDate;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.AiReview;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;

import java.time.OffsetDateTime;
import java.util.List;

/** Response của module pharmacy. */
public final class PharmacyDtos {

    private PharmacyDtos() {}

    /**
     * Đơn thuốc đã ký / đã phát của một lượt khám (khu bệnh nhân, chỉ đọc). status: SIGNED hoặc DISPENSED; đơn DRAFT
     * không trả về (coi như chưa kê — AC-33).
     */
    public record PrescriptionView(String nationalRxCode, String status, OffsetDateTime signedAt,
                                   OffsetDateTime dispensedAt, List<PrescriptionLine> items) {}

    /**
     * Một dòng thuốc. Thuốc thay thế đã được duyệt (APPROVED) thì drug* là thuốc thay thế và substituted = true; đang chờ
     * hoặc bị từ chối thì là thuốc gốc (AC-32). unit vừa là đơn vị số lượng vừa là dạng bào chế (bảng drug không có cột
     * dạng bào chế riêng).
     */
    public record PrescriptionLine(String drugName, String activeIngredient, String unit, String dosage, short days,
                                   int quantity, boolean substituted, String intakeText) {}

    public record DrugRow(Long id, String name, String activeIngredient, String unit,
                          BigDecimal salePrice, int minStock, boolean active, int availableQuantity, boolean lowStock) {
        public static DrugRow of(Drug d, int available) {
            return new DrugRow(d.getId(), d.getName(), d.getActiveIngredient(), d.getUnit(), d.getSalePrice(),
                    d.getMinStock(), d.isActive(), available, available < d.getMinStock());
        }
    }

    public record BatchRow(Long id, String batchNo, LocalDate expiryDate, int quantity,
                           BigDecimal importPrice, String supplier, OffsetDateTime receivedAt, boolean expired) {}

    public record BatchRequest(@NotBlank @Size(max=30) String batchNo,
                               @NotNull LocalDate expiryDate,
                               @Min(0) int quantity,
                               @NotNull @DecimalMin("0") BigDecimal importPrice,
                               @Size(max=200) String supplier) {}

    public record StockAdjustmentRequest(@NotNull Long drugId, @NotNull Long batchId,
                                         @NotNull Integer changeQuantity,
                                         @NotBlank @Size(max=255) String reason) {}

    public record StockAdjustmentRow(Long id, Long drugId, Long batchId, int quantityBefore,
                                     int quantityAfter, int changeQuantity, String reason,
                                     OffsetDateTime createdAt) {}

    public record PurchaseRequestRow(Long id, Long drugId, String drugName, int quantity,
                                     String note, String status, OffsetDateTime createdAt) {}

    public record PurchaseRequestRequest(@NotNull Long drugId, @Min(1) int quantity,
                                         @Size(max=255) String note) {}

    public record PrescriptionItemRow(Long id, Long drugId, String drugName, int quantity,
                                      String dosage, short days, Long substituteDrugId,
                                      String substituteDrugName, String substituteStatus, String intakeText) {}

    public record PrescriptionRow(Long id, Long appointmentId, String nationalRxCode, String status,
                                  OffsetDateTime signedAt, OffsetDateTime dispensedAt, int itemCount) {}

    public record PrescriptionDetail(Long id, Long appointmentId, String nationalRxCode, String status,
                                     OffsetDateTime signedAt, OffsetDateTime dispensedAt,
                                     List<PrescriptionItemRow> items, List<SafetyWarning> warnings,
                                     String overrideReason, AiReview aiReview) {}

    public record DispenseResult(Long id, String status, OffsetDateTime dispensedAt,
                                 List<PrescriptionItemRow> items) {}

    public record SubstituteRequest(@NotNull Long substituteDrugId,
                                    @Size(max=255) String reason) {}

    public record SaleItem(@NotNull Long drugId, @Min(1) int quantity) {}
    public record OverTheCounterSaleRequest(Long patientId,
                                            @NotEmpty @Valid List<SaleItem> items) {}
    public record SaleLine(Long drugId, String drugName, int quantity, BigDecimal unitPrice, BigDecimal amount) {}
    public record OverTheCounterSaleResponse(Long invoiceId, String invoiceNo, BigDecimal total,
                                             String status, List<SaleLine> items) {}

    public record StockAlertRow(Long id, String name, int availableQuantity, int minStock) {}
}
