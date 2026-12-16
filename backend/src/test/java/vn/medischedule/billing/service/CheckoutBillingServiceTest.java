package vn.medischedule.billing.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.medischedule.billing.domain.Invoice;
import vn.medischedule.billing.domain.InvoiceItem;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutItemRequest;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutPreview;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutRequest;
import vn.medischedule.billing.dto.CheckoutDtos.InvoiceDetail;
import vn.medischedule.billing.dto.CheckoutDtos.RefundRequest;
import vn.medischedule.billing.repository.InvoiceItemRepository;
import vn.medischedule.billing.repository.InvoiceRepository;
import vn.medischedule.billing.repository.MedicalServiceRepository;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckoutBillingServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-13T03:00:00Z"), ZONE);

    @Mock InvoiceRepository invoices;
    @Mock InvoiceItemRepository invoiceItems;
    @Mock MedicalServiceRepository services;

    CheckoutBillingService service;

    @BeforeEach
    void setUp() {
        service = new CheckoutBillingService(invoices, invoiceItems, services, FIXED_CLOCK);
    }

    private Object[] sampleContext(boolean designated, String bhytNumber, LocalDate bhytValidTo, Integer bhytRate) {
        return new Object[]{
                10L, "BK123456", LocalDate.of(2026, 12, 13), "Sáng", 1, "CHECKED_IN",
                20L, "BN000020", "Nguyễn Văn A", "0901234567", "Hà Nội",
                bhytNumber, bhytValidTo, bhytRate,
                "BS. Trần Minh Khoa", 1L, "Nội tổng quát", "Phòng 101", designated
        };
    }

    private MedicalService svc(Long id, String name, MedicalService.Type type, Long specId, long price) {
        MedicalService s = new MedicalService();
        s.setId(id);
        s.setName(name);
        s.setType(type);
        s.setSpecialtyId(specId);
        s.setPrice(BigDecimal.valueOf(price));
        s.setActive(true);
        return s;
    }

    @Test
    void previewCalculatesConsultDesignationLabsAndBhytEvenBeforeDone() {
        MedicalService consult = svc(1L, "Khám Nội tổng quát", MedicalService.Type.CONSULT, 1L, 200_000);
        MedicalService desig = svc(2L, "Phụ phí chỉ định Nội", MedicalService.Type.DESIGNATION_FEE, 1L, 100_000);
        MedicalService lab = svc(3L, "Xét nghiệm công thức máu", MedicalService.Type.LAB, null, 150_000);

        when(invoices.findAppointmentBillingContext(10L))
                .thenReturn(Collections.singletonList(sampleContext(true, "DN4010012345678", LocalDate.of(2027, 1, 1), 80)));
        when(invoices.findByAppointmentIdOrderByIdDesc(10L)).thenReturn(List.of());
        when(services.findFirstByTypeAndSpecialtyIdAndActiveTrue(MedicalService.Type.CONSULT, 1L))
                .thenReturn(Optional.of(consult));
        when(services.findFirstByTypeAndSpecialtyIdAndActiveTrue(MedicalService.Type.DESIGNATION_FEE, 1L))
                .thenReturn(Optional.of(desig));
        when(invoices.findBillableLabOrders(10L))
                .thenReturn(Collections.singletonList(new Object[]{3L, "Xét nghiệm công thức máu", BigDecimal.valueOf(150_000)}));
        when(services.findAll()).thenReturn(List.of(consult, desig, lab));

        CheckoutPreview preview = service.preview(10L);

        assertThat(preview.unpaidItems()).hasSize(3);
        assertThat(preview.suggestedTotal()).isEqualByComparingTo("450000");
        assertThat(preview.bhytActive()).isTrue();
        // BHYT 80% chỉ áp dụng trên 150.000đ cận lâm sàng (LAB) = 120.000đ, không áp dụng cho phí khám & phụ phí chỉ định
        assertThat(preview.suggestedInsuranceAmount()).isEqualByComparingTo("120000");
    }

    @Test
    void checkoutCreatesPaidInvoiceAndRejectsExcessiveDeduction() {
        MedicalService consult = svc(1L, "Khám Nội tổng quát", MedicalService.Type.CONSULT, 1L, 200_000);

        when(invoices.findAppointmentBillingContext(10L))
                .thenReturn(Collections.singletonList(sampleContext(false, null, null, null)));
        when(services.findAllById(anyCollection())).thenReturn(List.of(consult));

        CheckoutRequest invalidReq = new CheckoutRequest(
                List.of(new CheckoutItemRequest(1L, 1)),
                Invoice.PaymentMethod.CASH,
                BigDecimal.valueOf(150_000),
                BigDecimal.valueOf(100_000),
                null,
                null);

        assertThatThrownBy(() -> service.checkout(10L, 5L, invalidReq))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("không được vượt quá");

        when(invoices.findStaffIdByUserId(5L)).thenReturn(Optional.of(9L));
        when(invoices.existsByInvoiceNo(any())).thenReturn(false);
        when(invoices.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice saved = inv.getArgument(0);
            saved.setId(99L);
            return saved;
        });
        when(invoices.findById(99L)).thenAnswer(inv -> {
            Invoice i = new Invoice();
            i.setId(99L);
            i.setInvoiceNo("HD20261213-ABCDEF");
            i.setEinvoiceCode("EV-20261213-12345678");
            i.setAppointmentId(10L);
            i.setPatientId(20L);
            i.setTotal(BigDecimal.valueOf(200_000));
            i.setInsuranceAmount(BigDecimal.ZERO);
            i.setDiscountAmount(BigDecimal.valueOf(20_000));
            i.setPaymentMethod(Invoice.PaymentMethod.QR);
            i.setGatewayTxnId("FT99999");
            i.setStatus(Invoice.Status.PAID);
            i.setCashierId(9L);
            return Optional.of(i);
        });
        when(invoices.findStaffNameById(9L)).thenReturn(Optional.of("Nguyễn Thu Hà"));
        when(invoiceItems.findByInvoiceIdOrderByIdAsc(99L)).thenReturn(List.of());

        CheckoutRequest validReq = new CheckoutRequest(
                List.of(new CheckoutItemRequest(1L, 1)),
                Invoice.PaymentMethod.QR,
                BigDecimal.ZERO,
                BigDecimal.valueOf(20_000),
                "FT99999",
                "Thu phí khám");

        InvoiceDetail detail = service.checkout(10L, 5L, validReq);

        ArgumentCaptor<InvoiceItem> itemCaptor = ArgumentCaptor.forClass(InvoiceItem.class);
        verify(invoiceItems).save(itemCaptor.capture());
        assertThat(itemCaptor.getValue().getAmount()).isEqualByComparingTo("200000");
        assertThat(detail.payableAmount()).isEqualByComparingTo("180000");
        assertThat(detail.status()).isEqualTo(Invoice.Status.PAID);
        assertThat(detail.cashierName()).isEqualTo("Nguyễn Thu Hà");
    }

    @Test
    void refundTransitionsPaidToRefunded() {
        Invoice inv = new Invoice();
        inv.setId(50L);
        inv.setInvoiceNo("HD20261213-000001");
        inv.setTotal(BigDecimal.valueOf(200_000));
        inv.setInsuranceAmount(BigDecimal.ZERO);
        inv.setDiscountAmount(BigDecimal.ZERO);
        inv.setStatus(Invoice.Status.PAID);

        when(invoices.findById(50L)).thenReturn(Optional.of(inv));
        when(invoiceItems.findByInvoiceIdOrderByIdAsc(50L)).thenReturn(List.of());

        InvoiceDetail refunded = service.refund(50L, new RefundRequest("Khách hủy dịch vụ"));

        assertThat(refunded.status()).isEqualTo(Invoice.Status.REFUNDED);
        assertThat(refunded.refundReason()).isEqualTo("Khách hủy dịch vụ");
    }

    @Test
    void checkoutRejectsUncheckedInAppointment() {
        Object[] bookedCtx = new Object[]{
                10L, "BK123456", LocalDate.of(2026, 12, 13), "Sáng", null, "BOOKED",
                20L, "BN000020", "Nguyễn Văn A", "0901234567", "Hà Nội",
                null, null, null,
                null, 1L, "Nội tổng quát", null, false
        };
        when(invoices.findAppointmentBillingContext(10L)).thenReturn(Collections.singletonList(bookedCtx));

        CheckoutRequest req = new CheckoutRequest(
                List.of(new CheckoutItemRequest(1L, 1)),
                Invoice.PaymentMethod.CASH,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                null,
                null);

        assertThatThrownBy(() -> service.checkout(10L, 5L, req))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("chưa check-in");
    }
}
