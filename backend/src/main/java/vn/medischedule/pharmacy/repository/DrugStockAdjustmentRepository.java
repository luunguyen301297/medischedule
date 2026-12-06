package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.pharmacy.domain.DrugStockAdjustment;

public interface DrugStockAdjustmentRepository extends JpaRepository<DrugStockAdjustment, Long> {
}
