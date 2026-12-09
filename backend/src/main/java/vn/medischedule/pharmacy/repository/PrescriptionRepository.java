package vn.medischedule.pharmacy.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.Prescription;
import vn.medischedule.pharmacy.domain.PrescriptionItem;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    /** Mỗi lượt khám tối đa một đơn (prescription.appointment_id UNIQUE). */
    Optional<Prescription> findByAppointmentId(Long appointmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prescription p where p.appointmentId = :appointmentId")
    Optional<Prescription> lockByAppointmentId(@Param("appointmentId") Long appointmentId);

    List<Prescription> findByAppointmentIdInAndStatusNotOrderBySignedAtDescIdDesc(
            Collection<Long> appointmentIds, Prescription.Status excludedStatus);

    /** Khóa đơn thuốc bằng lock ghi để đảm bảo không có sự thay đổi đồng thời. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prescription p where p.id = :id")
    Optional<Prescription> lockById(@Param("id") Long id);

    /** Dòng thuốc của đơn kèm thuốc kê và thuốc thay thế trong một query (không N+1). */
    @Query("""
            select i from PrescriptionItem i
            join fetch i.drug
            left join fetch i.substituteDrug
            where i.prescription.id = :prescriptionId
            order by i.id
            """)
    List<PrescriptionItem> findItems(@Param("prescriptionId") Long prescriptionId);

    /** Dòng thuốc của các đơn đã ký / đã phát thuộc nhiều lượt khám, một query (tổng hợp bệnh án). */
    @Query("""
            select i from PrescriptionItem i
            join fetch i.prescription rx
            join fetch i.drug
            left join fetch i.substituteDrug
            where rx.appointmentId in :appointmentIds
              and rx.status <> vn.medischedule.pharmacy.domain.Prescription.Status.DRAFT
            order by i.id
            """)
    List<PrescriptionItem> findIssuedItemsForAppointments(@Param("appointmentIds") Collection<Long> appointmentIds);
}
