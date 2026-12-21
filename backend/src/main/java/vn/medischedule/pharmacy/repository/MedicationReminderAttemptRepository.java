package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.pharmacy.domain.MedicationReminderAttempt;

import java.util.Optional;

public interface MedicationReminderAttemptRepository extends JpaRepository<MedicationReminderAttempt, Long> {
    Optional<MedicationReminderAttempt> findByNotificationId(Long notificationId);

    Optional<MedicationReminderAttempt> findByOccurrenceIdAndAttemptNo(Long occurrenceId, short attemptNo);
}
