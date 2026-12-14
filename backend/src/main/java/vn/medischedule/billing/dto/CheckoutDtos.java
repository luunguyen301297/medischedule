package vn.medischedule.billing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import vn.medischedule.billing.domain.Invoice;
import vn.medischedule.billing.domain.MedicalService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO cho luồng Check-out, Thanh toán & Xuất hóa đơn tại quầy lễ tân (không gộp tiền thuốc). */
public final class CheckoutDtos {

    private CheckoutDtos() {}

    /** Trạng thái thu phí tổng hợp của một lượt khám. */
    public enum AppointmentBillingStatus {
        NONE,       // Chưa xuất hóa đơn nào
        PARTIAL,    // Đã thu một phần, vẫn còn dịch vụ phát sinh chưa thu
        PAID,       // Đã thu đủ
        REFUNDED    // Đã hoàn tiền toàn bộ
    }

    public record BillingSummary(
            int totalAppointments,
            int unpaidCount,
            int paidCount,
            BigDecimal totalRevenue,
            BigDecimal cashRevenue,
            BigDecimal qrRevenue,
            BigDecimal cardRevenue) {}

    public record CheckoutQueueRow(
            Long appointmentId,
            String bookingCode,
            LocalDate visitDate,
            String workShiftName,
            Integer queueNumber,
            String appointmentStatus,
            Long patientId,
            String patientCode,
            String patientName,
            String phone,
            String doctorName,
            Long specialtyId,
            String specialtyName,
            String roomName,
            boolean designated,
            BigDecimal remainingEstimate,
            BigDecimal paidTotal,
            int invoiceCount,
            Long latestInvoiceId,
            String latestInvoiceNo,
            AppointmentBillingStatus billingStatus) {}

    public record CheckoutQueueResponse(
            LocalDate date,
            BillingSummary summary,
            List<CheckoutQueueRow> items) {}

    public record BillingLinePreview(
            Long serviceId,
            String serviceName,
            MedicalService.Type serviceType,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal amount,
            String source) {}

    public record ServiceOption(
            Long id,
            String name,
            MedicalService.Type type,
            Long specialtyId,
            BigDecimal price) {}

    public record PaidInvoiceLite(
            Long id,
            String invoiceNo,
            String einvoiceCode,
            BigDecimal total,
            BigDecimal insuranceAmount,
            BigDecimal discountAmount,
            BigDecimal payableAmount,
            Invoice.PaymentMethod paymentMethod,
            Invoice.Status status,
            OffsetDateTime paidAt) {}

    public record CheckoutPreview(
            Long appointmentId,
            String bookingCode,
            LocalDate visitDate,
            String workShiftName,
            Integer queueNumber,
            String appointmentStatus,
            Long patientId,
            String patientCode,
            String patientName,
            String phone,
            String address,
            String bhytNumber,
            LocalDate bhytValidTo,
            Integer bhytRate,
            boolean bhytActive,
            String doctorName,
            Long specialtyId,
            String specialtyName,
            String roomName,
            boolean designated,
            List<BillingLinePreview> unpaidItems,
            List<PaidInvoiceLite> invoices,
            BigDecimal suggestedTotal,
            BigDecimal suggestedInsuranceAmount,
            List<ServiceOption> activeServices) {}

    public record CheckoutItemRequest(
            @NotNull(message = "Chọn dịch vụ") Long serviceId,
            @Min(value = 1, message = "Số lượng tối thiểu là 1")
            @Max(value = 99, message = "Số lượng tối đa là 99") int quantity) {}

    public record CheckoutRequest(
            @NotEmpty(message = "Cần ít nhất 1 dịch vụ để xuất hóa đơn")
            @Valid List<CheckoutItemRequest> items,
            @NotNull(message = "Chọn phương thức thanh toán") Invoice.PaymentMethod paymentMethod,
            @PositiveOrZero(message = "BHYT chi trả không được âm")
            @Digits(integer = 14, fraction = 0, message = "Số tiền BHYT phải là số nguyên VND")
            @DecimalMax(value = "999999999999", message = "Số tiền BHYT không hợp lệ") BigDecimal insuranceAmount,
            @PositiveOrZero(message = "Giảm giá không được âm")
            @Digits(integer = 14, fraction = 0, message = "Số tiền giảm giá phải là số nguyên VND")
            @DecimalMax(value = "999999999999", message = "Số tiền giảm giá không hợp lệ") BigDecimal discountAmount,
            @Size(max = 60, message = "Mã giao dịch tối đa 60 ký tự") String gatewayTxnId,
            @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {}

    public record InvoiceItemDto(
            Long id,
            Long serviceId,
            String serviceName,
            MedicalService.Type serviceType,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal amount) {}

    public record InvoiceDetail(
            Long id,
            String invoiceNo,
            String einvoiceCode,
            Long appointmentId,
            String bookingCode,
            LocalDate visitDate,
            Long patientId,
            String patientCode,
            String patientName,
            String phone,
            String address,
            String bhytNumber,
            String doctorName,
            String specialtyName,
            String roomName,
            BigDecimal total,
            BigDecimal insuranceAmount,
            BigDecimal discountAmount,
            BigDecimal payableAmount,
            Invoice.PaymentMethod paymentMethod,
            String gatewayTxnId,
            Invoice.Status status,
            String cashierName,
            OffsetDateTime paidAt,
            OffsetDateTime createdAt,
            String note,
            String refundReason,
            List<InvoiceItemDto> items) {}

    public record RefundRequest(
            @NotBlank(message = "Nhập lý do hoàn tiền")
            @Size(max = 255, message = "Lý do hoàn tiền tối đa 255 ký tự") String reason) {}
}
