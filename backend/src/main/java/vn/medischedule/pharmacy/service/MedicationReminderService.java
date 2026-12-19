package vn.medischedule.pharmacy.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderItem;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderRequest;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderAction;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderActionResponse;
import vn.medischedule.pharmacy.repository.PrescriptionItemRepository;
import vn.medischedule.pharmacy.repository.MedicationReminderRepository;
import vn.medischedule.pharmacy.domain.MedicationReminder;
import vn.medischedule.pharmacy.domain.MedicationReminderAttempt;
import vn.medischedule.pharmacy.domain.MedicationReminderOccurrence;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.pharmacy.repository.MedicationReminderAttemptRepository;
import vn.medischedule.pharmacy.repository.MedicationReminderOccurrenceRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class MedicationReminderService {
    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final PatientService patients;
    private final PrescriptionItemRepository items;
    private final MedicationReminderRepository reminders;
    private final MedicationReminderOccurrenceRepository occurrences;
    private final MedicationReminderAttemptRepository attempts;
    private final NotificationService notifications;

    @Transactional(readOnly = true)
    public List<ReminderItem> list(Long userId) {
        if (patients.ownedBy(userId).isEmpty()) return List.of();
        return items.findPatientMedicationItems(userId).stream().map(v -> {
            LocalDate dispensed = LocalDate.parse(v.getDispensedDate());
            LocalDate visit = LocalDate.parse(v.getVisitDate());
            LocalDate courseEnd = dispensed.plusDays(Math.max(0, v.getDays() - 1));
            List<String> times = reminders.findByPrescriptionItemIdOrderByReminderTime(v.getItemId()).stream()
                    .filter(MedicationReminder::isEnabled)
                    .map(r -> r.getReminderTime().toString())
                    .toList();
            return new ReminderItem(v.getItemId(), v.getAppointmentId(), visit,
                    v.getDrugName(), v.getActiveIngredient(), v.getDosage(), v.getDays(), courseEnd, times,
                    !times.isEmpty());
        }).filter(r -> !r.courseEndsOn().isBefore(LocalDate.now(CLINIC_ZONE))).toList();
    }

    public ReminderItem put(Long userId, Long itemId, ReminderRequest req) {
        PrescriptionItemRepository.MedicationOwnershipView own = items.findMedicationOwnership(itemId)
                .orElseThrow(() -> ApiException.notFound("MEDICATION_NOT_FOUND", "Không tìm thấy thuốc trong đơn của bạn"));
        if (own.getOwnerUserId() == null || !own.getOwnerUserId().equals(userId)) {
            throw ApiException.notFound("MEDICATION_NOT_FOUND", "Không tìm thấy thuốc trong đơn của bạn");
        }
        if (!"DISPENSED".equals(own.getPrescriptionStatus()) || own.getDispensedAt() == null) {
            throw ApiException.notFound("MEDICATION_NOT_FOUND", "Không tìm thấy thuốc trong đơn của bạn");
        }
        LocalDate courseEnd = own.getDispensedAt().atZoneSameInstant(CLINIC_ZONE).toLocalDate()
                .plusDays(Math.max(0, own.getDays() - 1));
        if (courseEnd.isBefore(LocalDate.now(CLINIC_ZONE))) {
            throw ApiException.notFound("MEDICATION_NOT_FOUND", "Không tìm thấy thuốc trong đơn của bạn");
        }

        LinkedHashSet<LocalTime> times = new LinkedHashSet<>();
        for (String value : req.reminderTimes()) {
            LocalTime time = LocalTime.parse(value);
            if (!times.add(time)) {
                throw ApiException.badRequest("VALIDATION_ERROR", "Giờ nhắc không được trùng");
            }
        }
        List<MedicationReminder> existing = reminders.findByPrescriptionItemIdOrderByReminderTime(itemId);
        Map<LocalTime, MedicationReminder> byTime = existing.stream()
            .collect(Collectors.toMap(MedicationReminder::getReminderTime, r -> r));
        for (MedicationReminder reminder : existing) {
            reminder.setEnabled(times.contains(reminder.getReminderTime()));
            reminders.save(reminder);
        }
        for (LocalTime time : times) {
            if (byTime.containsKey(time)) continue;
            MedicationReminder r = new MedicationReminder();
            r.setPrescriptionItemId(itemId);
            r.setReminderTime(time);
            r.setEnabled(true);
            reminders.save(r);
        }

        ReminderItem current = list(userId).stream()
                .filter(r -> r.prescriptionItemId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("MEDICATION_NOT_FOUND", "Không tìm thấy thuốc trong đơn của bạn"));
        return current;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void sendDueReminders() {
        LocalTime now = OffsetDateTime.now(CLINIC_ZONE).toLocalTime().withSecond(0).withNano(0);
        LocalDate today = LocalDate.now(CLINIC_ZONE);
        for (MedicationReminder reminder : reminders.findEnabledAt(now)) {
            PrescriptionItemRepository.MedicationOwnershipView own = items.findMedicationOwnership(reminder.getPrescriptionItemId()).orElse(null);
            if (own == null || own.getOwnerUserId() == null || own.getDispensedAt() == null
                    || !"DISPENSED".equals(own.getPrescriptionStatus())) continue;
            LocalDate courseEnd = own.getDispensedAt().atZoneSameInstant(CLINIC_ZONE).toLocalDate()
                    .plusDays(Math.max(0, own.getDays() - 1));
            if (courseEnd.isBefore(today)) continue;

            OffsetDateTime scheduledAt = today.atTime(reminder.getReminderTime()).atZone(CLINIC_ZONE).toOffsetDateTime();
                if (occurrences.insertPendingIfAbsent(reminder.getId(), scheduledAt) == 0) continue;
                MedicationReminderOccurrence occurrence = occurrences
                    .findByMedicationReminderIdAndScheduledAt(reminder.getId(), scheduledAt)
                    .orElseThrow(() -> new IllegalStateException("Occurrence vừa tạo không tìm thấy"));

            String dedupe = "medication:" + occurrence.getId() + ":1";
            notifications.sendInAppOnce(own.getOwnerUserId(), Notification.Type.MEDICATION_REMINDER,
                    own.getItemId(), "Đến giờ uống thuốc theo đơn của bạn.",
                    Map.of("actionRequired", true, "prescriptionItemId", own.getItemId(), "occurrenceId", occurrence.getId()),
                    null, dedupe);
            Notification notice = notifications.findByDedupeKey(dedupe).orElse(null);
            if (notice == null) continue;

            MedicationReminderAttempt attempt = new MedicationReminderAttempt();
            attempt.setOccurrenceId(occurrence.getId());
            attempt.setAttemptNo((short) 1);
            attempt.setNotificationId(notice.getId());
            attempt.setSentAt(OffsetDateTime.now(CLINIC_ZONE));
            attempts.save(attempt);

            occurrence.setState(MedicationReminderOccurrence.State.SENT);
            occurrences.save(occurrence);
        }
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void sendDueSnoozes() {
        OffsetDateTime now = OffsetDateTime.now(CLINIC_ZONE);
        for (MedicationReminderOccurrence occurrence : occurrences.findDueSnoozed(now)) {
            if (occurrence.getSnoozeCount() != 1) continue;
            MedicationReminder reminder = reminders.findById(occurrence.getMedicationReminderId()).orElse(null);
            if (reminder == null || !reminder.isEnabled()) {
                expire(occurrence, now);
                continue;
            }
            PrescriptionItemRepository.MedicationOwnershipView own = items.findMedicationOwnership(reminder.getPrescriptionItemId()).orElse(null);
                if (own == null || own.getOwnerUserId() == null || own.getDispensedAt() == null
                    || !"DISPENSED".equals(own.getPrescriptionStatus())) {
                expire(occurrence, now);
                continue;
            }
                LocalDate courseEnd = own.getDispensedAt().atZoneSameInstant(CLINIC_ZONE).toLocalDate()
                    .plusDays(Math.max(0, own.getDays() - 1));
            if (courseEnd.isBefore(LocalDate.now(CLINIC_ZONE))) {
                expire(occurrence, now);
                continue;
            }

            String dedupe = "medication:" + occurrence.getId() + ":2";
            occurrence.setState(MedicationReminderOccurrence.State.PENDING);
            occurrence.setSnoozedUntil(null);
            occurrences.save(occurrence);
            notifications.sendInAppOnce(own.getOwnerUserId(), Notification.Type.MEDICATION_REMINDER,
                    own.getItemId(), "Nhắc lại: đến giờ uống thuốc theo đơn của bạn.",
                    Map.of("actionRequired", true, "prescriptionItemId", own.getItemId(), "occurrenceId", occurrence.getId()),
                    null, dedupe);
            Notification notice = notifications.findByDedupeKey(dedupe).orElse(null);
            if (notice == null) continue;

            if (attempts.findByNotificationId(notice.getId()).isPresent()) continue;
            MedicationReminderAttempt attempt = new MedicationReminderAttempt();
            attempt.setOccurrenceId(occurrence.getId());
            attempt.setAttemptNo((short) 2);
            attempt.setNotificationId(notice.getId());
            attempt.setSentAt(now);
            attempts.save(attempt);

            occurrence.setState(MedicationReminderOccurrence.State.SENT);
            occurrences.save(occurrence);
        }
    }

    private void expire(MedicationReminderOccurrence occurrence, OffsetDateTime now) {
        occurrence.setState(MedicationReminderOccurrence.State.EXPIRED);
        occurrence.setSnoozedUntil(null);
        occurrence.setHandledAt(now);
        occurrences.save(occurrence);
    }

    public ReminderActionResponse action(Long userId, Long notificationId, ReminderAction req) {
        notifications.findInAppMedication(userId, notificationId)
                .orElseThrow(() -> ApiException.notFound("NOTIFICATION_NOT_FOUND", "Không tìm thấy thông báo nhắc thuốc"));
        MedicationReminderAttempt attempt = attempts.findByNotificationId(notificationId)
            .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                "REMINDER_ALREADY_HANDLED", "Thông báo nhắc thuốc đã được xử lý"));
        MedicationReminderOccurrence occurrence = occurrences.findByIdForUpdate(attempt.getOccurrenceId())
            .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                "REMINDER_ALREADY_HANDLED", "Thông báo nhắc thuốc đã được xử lý"));

        if (occurrence.getState() != MedicationReminderOccurrence.State.SENT) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                    "REMINDER_ALREADY_HANDLED", "Thông báo nhắc thuốc đã được xử lý");
        }
        short currentAttemptNo = occurrence.getSnoozeCount() == 1 ? (short) 2 : (short) 1;
        MedicationReminderAttempt currentAttempt = attempts
                .findByOccurrenceIdAndAttemptNo(occurrence.getId(), currentAttemptNo)
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                        "REMINDER_ALREADY_HANDLED", "Thông báo nhắc thuốc đã được xử lý"));
        if (!currentAttempt.getNotificationId().equals(notificationId)) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                    "REMINDER_ALREADY_HANDLED", "Thông báo nhắc thuốc đã được xử lý");
        }

        if ("TAKEN".equals(req.action())) {
            if (req.snoozeMinutes() != null) {
                throw ApiException.badRequest("VALIDATION_ERROR", "Không gửi snoozeMinutes khi chọn Đã uống");
            }
            occurrence.setState(MedicationReminderOccurrence.State.DONE);
            occurrence.setHandledAt(OffsetDateTime.now(CLINIC_ZONE));
            occurrences.save(occurrence);
            notifications.markMedicationActionHandled(userId, notificationId);
            return new ReminderActionResponse(notificationId, "DONE", null);
        }

        if (!"SNOOZE".equals(req.action()) || req.snoozeMinutes() == null
                || (req.snoozeMinutes() != 15 && req.snoozeMinutes() != 60)
                || occurrence.getSnoozeCount() >= 1) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Lựa chọn nhắc lại không hợp lệ");
        }
        OffsetDateTime snoozedUntil = OffsetDateTime.now(CLINIC_ZONE).plusMinutes(req.snoozeMinutes());
        occurrence.setState(MedicationReminderOccurrence.State.SNOOZED);
        occurrence.setSnoozedUntil(snoozedUntil);
        occurrence.setSnoozeCount((short) 1);
        occurrence.setHandledAt(null);
        occurrences.save(occurrence);
        notifications.markMedicationActionHandled(userId, notificationId);
        return new ReminderActionResponse(notificationId, "SNOOZED", snoozedUntil);
    }
}
