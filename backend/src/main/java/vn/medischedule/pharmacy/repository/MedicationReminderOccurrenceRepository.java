package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.MedicationReminderOccurrence;

import java.time.OffsetDateTime;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;

public interface MedicationReminderOccurrenceRepository extends JpaRepository<MedicationReminderOccurrence, Long> {
    Optional<MedicationReminderOccurrence> findByMedicationReminderIdAndScheduledAt(Long medicationReminderId, OffsetDateTime scheduledAt);

    @Modifying
    @Query(value = """
            INSERT INTO medication_reminder_occurrence (medication_reminder_id, scheduled_at, state)
            VALUES (:reminderId, :scheduledAt, 'PENDING')
            ON CONFLICT (medication_reminder_id, scheduled_at) DO NOTHING
            """, nativeQuery = true)
    int insertPendingIfAbsent(@Param("reminderId") Long reminderId,
                              @Param("scheduledAt") OffsetDateTime scheduledAt);

    @Query("SELECT mro FROM MedicationReminderOccurrence mro WHERE mro.state = :state AND mro.snoozedUntil <= :snoozedUntil")
    List<MedicationReminderOccurrence> findSnoozedOccurrences(@Param("state") String state, @Param("snoozedUntil") OffsetDateTime snoozedUntil);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from MedicationReminderOccurrence o where o.state = vn.medischedule.pharmacy.domain.MedicationReminderOccurrence.State.SNOOZED and o.snoozedUntil <= :now")
    List<MedicationReminderOccurrence> findDueSnoozed(@Param("now") OffsetDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from MedicationReminderOccurrence o where o.id = :id")
    Optional<MedicationReminderOccurrence> findByIdForUpdate(@Param("id") Long id);
}
