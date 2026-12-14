package vn.medischedule.billing.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.billing.dto.CheckoutDtos.AppointmentBillingStatus;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutPreview;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutQueueResponse;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutRequest;
import vn.medischedule.billing.dto.CheckoutDtos.InvoiceDetail;
import vn.medischedule.billing.dto.CheckoutDtos.RefundRequest;
import vn.medischedule.billing.service.CheckoutBillingService;

import java.time.LocalDate;

/**
 * API Check-out, Thanh toán & Xuất hóa đơn tại quầy Lễ tân (ADMIN và RECEPTIONIST).
 * Không đặt dưới /api/admin vì SecurityConfig khóa prefix đó cho riêng ADMIN.
 */
@RestController
@RequestMapping("/api/reception/billing")
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
@RequiredArgsConstructor
public class ReceptionBillingController {

    private final CheckoutBillingService billing;

    @GetMapping("/queue")
    public CheckoutQueueResponse queue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) AppointmentBillingStatus status,
            @RequestParam(required = false) String q) {
        return billing.queue(date, status, q);
    }

    @GetMapping("/appointments/{appointmentId}/preview")
    public CheckoutPreview preview(@PathVariable Long appointmentId) {
        return billing.preview(appointmentId);
    }

    @PostMapping("/appointments/{appointmentId}/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceDetail checkout(
            @PathVariable Long appointmentId,
            @AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CheckoutRequest req) {
        return billing.checkout(appointmentId, me != null ? me.id() : null, req);
    }

    @GetMapping("/invoices/{invoiceId}")
    public InvoiceDetail invoiceDetail(@PathVariable Long invoiceId) {
        return billing.invoiceDetail(invoiceId);
    }

    @PostMapping("/invoices/{invoiceId}/refund")
    public InvoiceDetail refund(
            @PathVariable Long invoiceId,
            @Valid @RequestBody RefundRequest req) {
        return billing.refund(invoiceId, req);
    }
}
