package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.Prescription;
import vn.medischedule.pharmacy.domain.PrescriptionItem;

import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    /** Mỗi lượt khám tối đa một đơn (prescription.appointment_id UNIQUE). */
    Optional<Prescription> findByAppointmentId(Long appointmentId);

    /** Dòng thuốc của đơn kèm thuốc kê và thuốc thay thế trong một query (không N+1). */
    @Query("""
            select i from PrescriptionItem i
            join fetch i.drug
            left join fetch i.substituteDrug
            where i.prescription.id = :prescriptionId
            order by i.id
            """)
    List<PrescriptionItem> findItems(@Param("prescriptionId") Long prescriptionId);
}
