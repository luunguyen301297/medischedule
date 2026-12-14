package vn.medischedule.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.billing.domain.InvoiceItem;

import java.util.Collection;
import java.util.List;

public interface InvoiceItemRepository extends JpaRepository<InvoiceItem, Long> {

    List<InvoiceItem> findByInvoiceIdOrderByIdAsc(Long invoiceId);

    List<InvoiceItem> findByInvoiceIdInOrderByIdAsc(Collection<Long> invoiceIds);
}
