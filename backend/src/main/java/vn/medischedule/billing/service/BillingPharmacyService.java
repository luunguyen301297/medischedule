package vn.medischedule.billing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.billing.domain.Invoice;
import vn.medischedule.billing.domain.InvoiceItem;
import vn.medischedule.billing.repository.InvoiceItemRepository;
import vn.medischedule.billing.repository.InvoiceRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class BillingPharmacyService {
    private final InvoiceRepository invoices;
    private final InvoiceItemRepository invoiceItems;

    public record SaleLine(Long drugId, int quantity, BigDecimal unitPrice) {}

    public Invoice createUnpaidOverTheCounter(Long patientId, List<SaleLine> lines) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNo("INV-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        invoice.setPatientId(patientId);
        invoice.setStatus(Invoice.Status.UNPAID);
        invoice.setInsuranceAmount(BigDecimal.ZERO);
        invoice.setDiscountAmount(BigDecimal.ZERO);

        BigDecimal total = lines.stream().map(l -> l.unitPrice().multiply(BigDecimal.valueOf(l.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        invoice.setTotal(total);
        invoice = invoices.save(invoice);

        for (SaleLine line : lines) {
            InvoiceItem item = new InvoiceItem();
            item.setInvoice(invoice);
            item.setDrugId(line.drugId());
            item.setQuantity(line.quantity());
            item.setUnitPrice(line.unitPrice());
            item.setAmount(line.unitPrice().multiply(BigDecimal.valueOf(line.quantity())));
            invoiceItems.save(item);
        }
        return invoice;
    }
}
