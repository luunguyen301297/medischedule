package vn.medischedule.emr.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.booking.service.AppointmentService;
import vn.medischedule.emr.repository.FollowUpQueryRepository;
import vn.medischedule.emr.repository.FollowUpQueryRepository.FollowUpRowView;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AutomaticFollowUpSenderTest {

    private final FollowUpQueryRepository followUps = mock(FollowUpQueryRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AppointmentService appointments = mock(AppointmentService.class);
    private final AutomaticFollowUpSender sender =
            new AutomaticFollowUpSender(followUps, notifications, appointments);

    record Row(Long getRecordId, Long getPatientId, String getPatientCode, String getPatientName,
               String getDateOfBirth, String getGender, String getPhone, Long getOwnerUserId, String getAccountEmail,
               String getFollowUpDate, String getVisitDate, String getBookingCode, String getDoctorName,
               String getSpecialtyName, String getIcd10Code, String getDiagnosis, String getAdvice,
               Integer getRemindCount, Instant getLastRemindedAt) implements FollowUpRowView {}

    private static FollowUpRowView row(long id) {
        return new Row(id, id + 100, "BN" + id, "Patient", null, null, "0900000000", 50L, null,
                "2026-12-22", "2026-12-01", "ABC" + id, "Doctor", "Cardiology", null, "Diagnosis", null,
                0, null);
    }

    @Test
    void sendLocksAndRechecksThenUsesStableDedupeKey() {
        FollowUpRowView row = row(10L);
        when(followUps.findEligibleByIds(List.of(10L))).thenReturn(List.of(row));

        sender.send(row, LocalDate.parse(row.getFollowUpDate()), 3);

        verify(appointments).lockPhoneForReminder("0900000000");
        verify(notifications).sendInAppOnce(eq(50L), eq(Notification.Type.FOLLOW_UP), eq(10L), anyString(),
            any(Map.class), isNull(), eq("follow-up:10:3"));
    }

    @Test
    void sendSkipsIfRecordBecameIneligibleAfterSnapshot() {
        FollowUpRowView row = row(11L);
        when(followUps.findEligibleByIds(List.of(11L))).thenReturn(List.of());

        sender.send(row, LocalDate.parse(row.getFollowUpDate()), 1);

        verify(notifications, never()).sendInAppOnce(anyLong(), any(), anyLong(), anyString(), any(), any(), anyString());
    }

    @Test
    void sendSkipsUnlinkedPatientWithoutLockOrNotification() {
        FollowUpRowView row = new Row(12L, 112L, "BN12", "Patient", null, null, "0900000000", null, null,
                "2026-12-22", "2026-12-01", "ABC12", "Doctor", "Cardiology", null, "Diagnosis", null, 0, null);

        sender.send(row, LocalDate.parse(row.getFollowUpDate()), 3);

        verify(appointments, never()).lockPhoneForReminder(anyString());
        verify(notifications, never()).sendInAppOnce(anyLong(), any(), anyLong(), anyString(), any(), any(), anyString());
    }

    @Test
    void sendSkipsIfFollowUpDateChangedAfterScheduledSnapshot() {
        FollowUpRowView row = row(13L);
        FollowUpRowView changed = new Row(13L, 113L, "BN13", "Patient", null, null, "0900000000", 50L, null,
                "2026-12-23", "2026-12-01", "ABC13", "Doctor", "Cardiology", null, "Diagnosis", null,
                0, null);
        when(followUps.findEligibleByIds(List.of(13L))).thenReturn(List.of(changed));

        sender.send(row, LocalDate.parse("2026-12-22"), 3);

        verify(notifications, never()).sendInAppOnce(anyLong(), any(), anyLong(), anyString(), any(), any(), anyString());
    }

    @Test
    void sendSkipsIfPhoneChangedAfterLockSnapshot() {
        FollowUpRowView row = row(14L);
        FollowUpRowView changed = new Row(14L, 114L, "BN14", "Patient", null, null, "0900000001", 50L, null,
                "2026-12-22", "2026-12-01", "ABC14", "Doctor", "Cardiology", null, "Diagnosis", null,
                0, null);
        when(followUps.findEligibleByIds(List.of(14L))).thenReturn(List.of(changed));

        sender.send(row, LocalDate.parse("2026-12-22"), 3);

        verify(appointments).lockPhoneForReminder("0900000000");
        verify(notifications, never()).sendInAppOnce(anyLong(), any(), anyLong(), anyString(), any(), any(), anyString());
    }
}
