package vn.medischedule.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.billing.domain.Invoice;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    boolean existsByInvoiceNo(String invoiceNo);
}
