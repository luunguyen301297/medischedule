package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.MedicationReminder;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface MedicationReminderRepository extends JpaRepository<MedicationReminder, Long> {
    List<MedicationReminder> findByPrescriptionItemIdOrderByReminderTime(Long prescriptionItemId);

    Optional<MedicationReminder> findByPrescriptionItemIdAndReminderTime(Long prescriptionItemId, LocalTime reminderTime);

    @Query("select r from MedicationReminder r where r.enabled = true and r.reminderTime = :reminderTime")
    List<MedicationReminder> findEnabledAt(@Param("reminderTime") LocalTime reminderTime);
}
