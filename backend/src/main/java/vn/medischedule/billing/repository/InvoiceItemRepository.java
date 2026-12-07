package vn.medischedule.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.billing.domain.InvoiceItem;

public interface InvoiceItemRepository extends JpaRepository<InvoiceItem, Long> {
}
