package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.pharmacy.domain.PrescriptionItem;

import java.util.List;

public interface PrescriptionItemRepository extends JpaRepository<PrescriptionItem, Long> {
    List<PrescriptionItem> findByPrescriptionId(Long prescriptionId);
}
