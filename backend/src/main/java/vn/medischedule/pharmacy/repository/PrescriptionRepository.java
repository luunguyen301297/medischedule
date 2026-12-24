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
import java.time.LocalDate;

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

    /** Thuốc bệnh nhân còn trong đợt dùng, từ các đơn đã cấp của lượt khám khác. */
    @Query(value = """
            SELECT DISTINCT COALESCE(sd.name, d.name) AS "name",
                   COALESCE(sd.active_ingredient, d.active_ingredient) AS "ingredient"
            FROM prescription_item pi
            JOIN prescription rx ON rx.id = pi.prescription_id
            JOIN appointment a ON a.id = rx.appointment_id
            JOIN drug d ON d.id = pi.drug_id
            LEFT JOIN drug sd ON sd.id = pi.substitute_drug_id AND pi.substitute_status = 'APPROVED'
            WHERE a.patient_id = :patientId AND a.id <> :appointmentId
              AND rx.status = 'DISPENSED'
              AND (rx.dispensed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date + (pi.days - 1) >= :today
            """, nativeQuery = true)
    List<TakenView> findTaken(@Param("patientId") Long patientId, @Param("appointmentId") Long appointmentId,
                              @Param("today") LocalDate today);

    interface TakenView {
        String getName();
        String getIngredient();
    }

                @Query(value = """
                                                SELECT COALESCE(sd.name, d.name) || CASE WHEN pi.dosage IS NULL THEN '' ELSE ' - ' || pi.dosage END
                                                FROM prescription_item pi
                                                JOIN prescription rx ON rx.id = pi.prescription_id
                                                JOIN appointment a ON a.id = rx.appointment_id
                                                JOIN patient p ON p.id = a.patient_id
                                                JOIN drug d ON d.id = pi.drug_id
                                                LEFT JOIN drug sd ON sd.id = pi.substitute_drug_id AND pi.substitute_status = 'APPROVED'
                                                WHERE p.id = :patientId
                                                        AND p.merged_into_id IS NULL
                                                        AND rx.status = 'DISPENSED'
                                                        AND rx.dispensed_at IS NOT NULL
                                                        AND (rx.dispensed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date + (pi.days - 1) >= :today
                                                ORDER BY rx.dispensed_at DESC, pi.id DESC
                                                LIMIT 5
                                                """, nativeQuery = true)
                List<String> findCurrentMedicationContext(@Param("patientId") Long patientId, @Param("today") LocalDate today);
}
