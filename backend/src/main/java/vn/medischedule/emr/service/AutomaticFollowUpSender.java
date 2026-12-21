package vn.medischedule.emr.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.booking.service.AppointmentService;
import vn.medischedule.emr.repository.FollowUpQueryRepository;
import vn.medischedule.emr.repository.FollowUpQueryRepository.FollowUpRowView;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;

import java.util.List;
import java.util.Map;
import java.time.LocalDate;

/** Sends one automatic follow-up in its own transaction so phone locks and failures are isolated per patient. */
@Service
@RequiredArgsConstructor
public class AutomaticFollowUpSender {

    private final FollowUpQueryRepository followUps;
    private final NotificationService notifications;
    private final AppointmentService appointments;

    @Transactional
    public void send(FollowUpRowView row, LocalDate expectedFollowUpDate, int offsetDays) {
        if (row.getOwnerUserId() == null) return;
        String lockedPhone = row.getPhone();
        appointments.lockPhoneForReminder(lockedPhone);
        FollowUpRowView current = followUps.findEligibleByIds(List.of(row.getRecordId())).stream().findFirst().orElse(null);
        if (current == null || current.getOwnerUserId() == null) return;
        if (!expectedFollowUpDate.toString().equals(current.getFollowUpDate())
                || !java.util.Objects.equals(lockedPhone, current.getPhone())) return;
        String dedupe = "follow-up:" + current.getRecordId() + ":" + offsetDays;
        notifications.sendInAppOnce(current.getOwnerUserId(), Notification.Type.FOLLOW_UP, current.getRecordId(),
            FollowUpReminderService.content(current), payload(current), null, dedupe);
    }

    private static Map<String, Object> payload(FollowUpRowView row) {
        return Map.of("patientId", row.getPatientId(), "patientName", row.getPatientName(),
                "followUpDate", row.getFollowUpDate());
    }
}
