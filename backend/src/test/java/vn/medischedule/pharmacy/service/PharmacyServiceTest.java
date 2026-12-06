package vn.medischedule.pharmacy.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.billing.domain.Invoice;
import vn.medischedule.billing.service.BillingPharmacyService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.pharmacy.domain.Drug;
import vn.medischedule.pharmacy.domain.DrugBatch;
import vn.medischedule.pharmacy.dto.PharmacyDtos;
import vn.medischedule.pharmacy.repository.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PharmacyServiceTest {
    private DrugRepository drugs;
    private DrugBatchRepository batches;
    private PrescriptionRepository prescriptions;
    private PrescriptionItemRepository prescriptionItems;
    private DrugStockAdjustmentRepository adjustments;
    private PurchaseRequestRepository purchaseRequests;
    private BillingPharmacyService billing;
    private PharmacyService service;

    @BeforeEach
    void setUp() {
        drugs = mock(DrugRepository.class);
        batches = mock(DrugBatchRepository.class);
        prescriptions = mock(PrescriptionRepository.class);
        prescriptionItems = mock(PrescriptionItemRepository.class);
        adjustments = mock(DrugStockAdjustmentRepository.class);
        purchaseRequests = mock(PurchaseRequestRepository.class);
        billing = mock(BillingPharmacyService.class);
        service = new PharmacyService(drugs, batches, prescriptions, prescriptionItems, adjustments, purchaseRequests, billing);
    }

    @Test
    void overTheCounterRejectsInsufficientStock() {
        Drug drug = drug(1L, "Paracetamol", 1500);
        when(drugs.findById(1L)).thenReturn(Optional.of(drug));
        when(batches.findByDrugIdOrderByExpiryDateAscIdAsc(1L)).thenReturn(List.of(batch(1L, drug, 2)));

        PharmacyDtos.OverTheCounterSaleRequest req = new PharmacyDtos.OverTheCounterSaleRequest(
                null, List.of(new PharmacyDtos.SaleItem(1L, 5)));

        assertThatThrownBy(() -> service.overTheCounterSale(null, req))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("không đủ tồn kho");
        verify(billing, never()).createUnpaidOverTheCounter(any(), any());
    }

    @Test
    void overTheCounterCreatesUnpaidInvoiceAfterStockCheck() {
        Drug drug = drug(1L, "Paracetamol", 1500);
        when(drugs.findById(1L)).thenReturn(Optional.of(drug));
        when(batches.findByDrugIdOrderByExpiryDateAscIdAsc(1L)).thenReturn(List.of(batch(1L, drug, 10)));
        when(batches.fefoAvailable(1L, LocalDate.now())).thenReturn(List.of(batch(1L, drug, 10)));
        when(batches.lockById(1L)).thenReturn(Optional.of(batch(1L, drug, 10)));

        Invoice invoice = new Invoice();
        invoice.setId(99L);
        invoice.setInvoiceNo("INV-TEST");
        invoice.setStatus(Invoice.Status.UNPAID);
        invoice.setTotal(BigDecimal.valueOf(3000));
        when(billing.createUnpaidOverTheCounter(any(), any())).thenReturn(invoice);

        PharmacyDtos.OverTheCounterSaleRequest req = new PharmacyDtos.OverTheCounterSaleRequest(
                null, List.of(new PharmacyDtos.SaleItem(1L, 2)));

        PharmacyDtos.OverTheCounterSaleResponse result = service.overTheCounterSale(null, req);

        assertThat(result.invoiceNo()).isEqualTo("INV-TEST");
        assertThat(result.status()).isEqualTo("UNPAID");
        verify(billing).createUnpaidOverTheCounter(any(), any());
    }

    @Test
    void expiredBatchIsNotAvailable() {
        Drug drug = drug(1L, "Paracetamol", 1500);
        DrugBatch expired = batch(1L, drug, 100);
        expired.setExpiryDate(LocalDate.now().minusDays(1));
        when(drugs.findById(1L)).thenReturn(Optional.of(drug));
        when(batches.findByDrugIdOrderByExpiryDateAscIdAsc(1L)).thenReturn(List.of(expired));

        assertThat(service.getDrug(1L).availableQuantity()).isZero();
    }

    private static Drug drug(Long id, String name, int price) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setName(name);
        drug.setActiveIngredient(name);
        drug.setUnit("viên");
        drug.setSalePrice(BigDecimal.valueOf(price));
        drug.setMinStock(10);
        drug.setActive(true);
        return drug;
    }

    private static DrugBatch batch(Long id, Drug drug, int quantity) {
        DrugBatch batch = new DrugBatch();
        batch.setId(id);
        batch.setDrug(drug);
        batch.setBatchNo("LOT-1");
        batch.setExpiryDate(LocalDate.now().plusDays(365));
        batch.setQuantity(quantity);
        batch.setImportPrice(BigDecimal.valueOf(100));
        return batch;
    }
}
