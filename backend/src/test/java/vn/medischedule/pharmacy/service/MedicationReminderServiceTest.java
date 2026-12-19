package vn.medischedule.pharmacy.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.domain.MedicationReminder;
import vn.medischedule.pharmacy.domain.MedicationReminderAttempt;
import vn.medischedule.pharmacy.domain.MedicationReminderOccurrence;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderAction;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderRequest;
import vn.medischedule.pharmacy.repository.MedicationReminderAttemptRepository;
import vn.medischedule.pharmacy.repository.MedicationReminderOccurrenceRepository;
import vn.medischedule.pharmacy.repository.MedicationReminderRepository;
import vn.medischedule.pharmacy.repository.PrescriptionItemRepository;

import java.util.Optional;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MedicationReminderServiceTest {

    private final PatientService patients = mock(PatientService.class);
    private final PrescriptionItemRepository items = mock(PrescriptionItemRepository.class);
    private final MedicationReminderRepository reminders = mock(MedicationReminderRepository.class);
    private final MedicationReminderOccurrenceRepository occurrences = mock(MedicationReminderOccurrenceRepository.class);
    private final MedicationReminderAttemptRepository attempts = mock(MedicationReminderAttemptRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final MedicationReminderService service =
            new MedicationReminderService(patients, items, reminders, occurrences, attempts, notifications);

    @Test
    void put_hidesMedicationOwnedByAnotherPatient() {
        var ownership = mock(PrescriptionItemRepository.MedicationOwnershipView.class);
        when(items.findMedicationOwnership(20L)).thenReturn(Optional.of(ownership));
        when(ownership.getOwnerUserId()).thenReturn(999L);

        assertThatThrownBy(() -> service.put(1L, 20L, null))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("MEDICATION_NOT_FOUND"));
    }

        @Test
        void putDisablesRemovedTimesAndKeepsRowsForOccurrenceHistory() {
        var ownership = mock(PrescriptionItemRepository.MedicationOwnershipView.class);
        when(items.findMedicationOwnership(20L)).thenReturn(Optional.of(ownership));
        when(ownership.getItemId()).thenReturn(20L);
        when(ownership.getOwnerUserId()).thenReturn(1L);
        when(ownership.getPrescriptionStatus()).thenReturn("DISPENSED");
        when(ownership.getDispensedAt()).thenReturn(OffsetDateTime.now().minusDays(1));
        when(ownership.getDays()).thenReturn((short) 5);

        var profile = new PatientProfile(1L, "BN1", "Bệnh nhân", null, null, null, null, null,
            null, null, null, null, null, null, null);
        when(patients.ownedBy(1L)).thenReturn(Optional.of(profile));
        var item = mock(PrescriptionItemRepository.PatientMedicationView.class);
        when(item.getItemId()).thenReturn(20L);
        when(item.getAppointmentId()).thenReturn(30L);
        when(item.getVisitDate()).thenReturn(LocalDate.now().minusDays(2).toString());
        when(item.getDrugName()).thenReturn("Thuốc A");
        when(item.getDosage()).thenReturn("Theo toa");
        when(item.getDays()).thenReturn((short) 5);
        when(item.getDispensedDate()).thenReturn(LocalDate.now().minusDays(1).toString());
        when(items.findPatientMedicationItems(1L)).thenReturn(List.of(item));

        MedicationReminder oldTime = new MedicationReminder();
        oldTime.setPrescriptionItemId(20L);
        oldTime.setReminderTime(LocalTime.of(7, 0));
        oldTime.setEnabled(true);
        MedicationReminder newTime = new MedicationReminder();
        newTime.setPrescriptionItemId(20L);
        newTime.setReminderTime(LocalTime.of(19, 0));
        newTime.setEnabled(true);
        when(reminders.findByPrescriptionItemIdOrderByReminderTime(20L))
            .thenReturn(List.of(oldTime), List.of(oldTime, newTime));

        var response = service.put(1L, 20L, new ReminderRequest(List.of("19:00")));

        assertThat(oldTime.isEnabled()).isFalse();
        assertThat(response.reminderTimes()).containsExactly("19:00");
        verify(reminders).save(oldTime);
        verify(reminders).save(org.mockito.ArgumentMatchers.argThat(r ->
            r.getPrescriptionItemId().equals(20L) && r.getReminderTime().equals(LocalTime.of(19, 0))));
        }

    @Test
    void action_marksOnlyOwnedCurrentReminderAsDone() {
        when(notifications.findInAppMedication(1L, 30L)).thenReturn(Optional.of(new Notification()));
        MedicationReminderAttempt attempt = new MedicationReminderAttempt();
        attempt.setOccurrenceId(40L);
        attempt.setAttemptNo((short) 1);
        attempt.setNotificationId(30L);
        when(attempts.findByNotificationId(30L)).thenReturn(Optional.of(attempt));
        when(attempts.findByOccurrenceIdAndAttemptNo(40L, (short) 1)).thenReturn(Optional.of(attempt));
        MedicationReminderOccurrence occurrence = new MedicationReminderOccurrence();
        occurrence.setId(40L);
        occurrence.setState(MedicationReminderOccurrence.State.SENT);
        when(occurrences.findByIdForUpdate(40L)).thenReturn(Optional.of(occurrence));

        var response = service.action(1L, 30L, new ReminderAction("TAKEN", null));

        assertThat(response.occurrenceState()).isEqualTo("DONE");
        assertThat(occurrence.getState()).isEqualTo(MedicationReminderOccurrence.State.DONE);
        assertThat(occurrence.getHandledAt()).isNotNull();
        verify(occurrences).save(occurrence);
        verify(notifications).markMedicationActionHandled(1L, 30L);
    }

    @Test
    void action_snoozesAtMostOnceAndReturnsTheScheduledTime() {
        when(notifications.findInAppMedication(1L, 31L)).thenReturn(Optional.of(new Notification()));
        MedicationReminderAttempt attempt = new MedicationReminderAttempt();
        attempt.setOccurrenceId(41L);
        attempt.setAttemptNo((short) 1);
        attempt.setNotificationId(31L);
        when(attempts.findByNotificationId(31L)).thenReturn(Optional.of(attempt));
        when(attempts.findByOccurrenceIdAndAttemptNo(41L, (short) 1)).thenReturn(Optional.of(attempt));
        MedicationReminderOccurrence occurrence = new MedicationReminderOccurrence();
        occurrence.setId(41L);
        occurrence.setState(MedicationReminderOccurrence.State.SENT);
        when(occurrences.findByIdForUpdate(41L)).thenReturn(Optional.of(occurrence));

        var response = service.action(1L, 31L, new ReminderAction("SNOOZE", 15));

        assertThat(response.occurrenceState()).isEqualTo("SNOOZED");
        assertThat(response.snoozedUntil()).isNotNull();
        assertThat(occurrence.getState()).isEqualTo(MedicationReminderOccurrence.State.SNOOZED);
        assertThat(occurrence.getSnoozeCount()).isEqualTo((short) 1);
        assertThat(occurrence.getSnoozedUntil()).isEqualTo(response.snoozedUntil());
        verify(notifications).markMedicationActionHandled(1L, 31L);
    }

    @Test
    void action_rejectsNotificationFromAnotherPatientBeforeLoadingAttempt() {
        when(notifications.findInAppMedication(1L, 32L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.action(1L, 32L, new ReminderAction("TAKEN", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("NOTIFICATION_NOT_FOUND"));
        verify(attempts, never()).findByNotificationId(32L);
    }

    @Test
    void sendDueSnoozesSkipsPrescriptionAfterCourseEnded() {
        MedicationReminderOccurrence occurrence = new MedicationReminderOccurrence();
        occurrence.setMedicationReminderId(60L);
        occurrence.setState(MedicationReminderOccurrence.State.SNOOZED);
        occurrence.setSnoozeCount((short) 1);
        when(occurrences.findDueSnoozed(org.mockito.ArgumentMatchers.any())).thenReturn(List.of(occurrence));

        MedicationReminder reminder = new MedicationReminder();
        reminder.setId(60L);
        reminder.setPrescriptionItemId(70L);
        reminder.setEnabled(true);
        when(reminders.findById(60L)).thenReturn(Optional.of(reminder));

        var ownership = mock(PrescriptionItemRepository.MedicationOwnershipView.class);
        when(items.findMedicationOwnership(70L)).thenReturn(Optional.of(ownership));
        when(ownership.getOwnerUserId()).thenReturn(1L);
        when(ownership.getPrescriptionStatus()).thenReturn("DISPENSED");
        when(ownership.getDispensedAt()).thenReturn(OffsetDateTime.now().minusDays(5));
        when(ownership.getDays()).thenReturn((short) 1);

        service.sendDueSnoozes();

        assertThat(occurrence.getState()).isEqualTo(MedicationReminderOccurrence.State.EXPIRED);
        assertThat(occurrence.getHandledAt()).isNotNull();
        verify(notifications, never()).sendInAppOnce(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void action_rejectsOldNotificationAfterSnoozeResend() {
        when(notifications.findInAppMedication(1L, 33L)).thenReturn(Optional.of(new Notification()));
        MedicationReminderAttempt oldAttempt = new MedicationReminderAttempt();
        oldAttempt.setOccurrenceId(42L);
        oldAttempt.setAttemptNo((short) 1);
        oldAttempt.setNotificationId(33L);
        when(attempts.findByNotificationId(33L)).thenReturn(Optional.of(oldAttempt));
        MedicationReminderOccurrence occurrence = new MedicationReminderOccurrence();
        occurrence.setId(42L);
        occurrence.setState(MedicationReminderOccurrence.State.SENT);
        occurrence.setSnoozeCount((short) 1);
        when(occurrences.findByIdForUpdate(42L)).thenReturn(Optional.of(occurrence));
        when(attempts.findByOccurrenceIdAndAttemptNo(42L, (short) 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.action(1L, 33L, new ReminderAction("TAKEN", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("REMINDER_ALREADY_HANDLED"));
        verify(occurrences, never()).save(occurrence);
    }
}
