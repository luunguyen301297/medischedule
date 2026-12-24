package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.MedicationReminder;

import java.util.List;

public interface MedicationReminderRepository extends JpaRepository<MedicationReminder, Long> {
    List<MedicationReminder> findByPrescriptionItemIdOrderByReminderTime(Long prescriptionItemId);

    /** hhmm là chuỗi: tham số LocalTime bị Hibernate đổi múi giờ nên không khớp khi server chạy UTC (xem WorkShift). */
    @Query(value = "SELECT * FROM medication_reminder WHERE enabled AND reminder_time = CAST(:hhmm AS time)",
            nativeQuery = true)
    List<MedicationReminder> findEnabledAt(@Param("hhmm") String hhmm);
}
