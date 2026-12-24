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
import vn.medischedule.pharmacy.domain.PatientMealTime;
import vn.medischedule.pharmacy.dto.Intake;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.MealTimes;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.SuggestedTime;
import vn.medischedule.pharmacy.repository.PatientMealTimeRepository;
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
    private final PatientMealTimeRepository mealTimes;

    @Transactional(readOnly = true)
    public List<ReminderItem> list(Long userId) {
        if (patients.ownedBy(userId).isEmpty()) return List.of();
        PatientMealTime meals = meals(userId);
        return items.findPatientMedicationItems(userId).stream().map(v -> {
            LocalDate dispensed = LocalDate.parse(v.getDispensedDate());
            LocalDate visit = LocalDate.parse(v.getVisitDate());
            LocalDate courseEnd = dispensed.plusDays(Math.max(0, v.getDays() - 1));
            List<String> times = reminders.findByPrescriptionItemIdOrderByReminderTime(v.getItemId()).stream()
                    .filter(MedicationReminder::isEnabled)
                    .map(r -> r.getReminderTime().toString())
                    .toList();
            Intake intake = Intake.of(v.getIntakeSlots(), v.getMealRelation(), v.getMealOffsetMinutes());
            return new ReminderItem(v.getItemId(), v.getAppointmentId(), visit,
                    v.getDrugName(), v.getActiveIngredient(), v.getDosage(), v.getDays(), courseEnd, times,
                    !times.isEmpty(), intake == null ? null : intake.text(), suggested(intake, meals));
        }).filter(r -> !r.courseEndsOn().isBefore(LocalDate.now(CLINIC_ZONE))).toList();
    }

    @Transactional(readOnly = true)
    public MealTimes mealTimes(Long userId) {
        return toDto(meals(userId));
    }

    /** Chỉ đổi giờ gợi ý; giờ nhắc đã bật giữ nguyên tới khi bệnh nhân bấm dùng giờ mới (AC-24). */
    public MealTimes putMealTimes(Long userId, MealTimes req) {
        PatientMealTime m = meals(userId);
        m.setBreakfast(LocalTime.parse(req.breakfast()));
        m.setLunch(LocalTime.parse(req.lunch()));
        m.setDinner(LocalTime.parse(req.dinner()));
        m.setBedtime(LocalTime.parse(req.bedtime()));
        if (!m.getBreakfast().isBefore(m.getLunch()) || !m.getLunch().isBefore(m.getDinner())
                || !m.getDinner().isBefore(m.getBedtime())) {
            throw ApiException.badRequest("VALIDATION_ERROR",
                    "Giờ ăn sáng, trưa, tối và giờ đi ngủ phải theo thứ tự trong ngày");
        }
        mealTimes.save(m);
        return toDto(m);
    }

    private static MealTimes toDto(PatientMealTime m) {
        return new MealTimes(m.getBreakfast().toString(), m.getLunch().toString(), m.getDinner().toString(),
                m.getBedtime().toString());
    }

    private PatientMealTime meals(Long userId) {
        return mealTimes.findById(userId).orElseGet(() -> {
            PatientMealTime m = new PatientMealTime();
            m.setUserId(userId);
            m.setBreakfast(LocalTime.of(7, 0));
            m.setLunch(LocalTime.of(12, 0));
            m.setDinner(LocalTime.of(19, 0));
            m.setBedtime(LocalTime.of(22, 0));
            return m;
        });
    }

    private static LocalTime timeOf(Intake intake, Intake.Slot slot, PatientMealTime m) {
        return intake.timeOf(slot, switch (slot) {
            case MORNING -> m.getBreakfast();
            case NOON -> m.getLunch();
            case EVENING -> m.getDinner();
            case BEDTIME -> m.getBedtime();
        });
    }

    private static List<SuggestedTime> suggested(Intake intake, PatientMealTime meals) {
        if (intake == null) return List.of();
        return intake.slots().stream()
                .map(s -> new SuggestedTime(timeOf(intake, s, meals).toString(), intake.slotText(s))).toList();
    }

    /** "Uống Omeprazol 20mg trước bữa sáng 30 phút."; giờ tự chọn khác giờ gợi ý thì không nêu buổi (AC-25). */
    private String message(PrescriptionItemRepository.MedicationOwnershipView own, LocalTime at) {
        Intake intake = Intake.of(own.getIntakeSlots(), own.getMealRelation(), own.getMealOffsetMinutes());
        String drug = own.getDrugName();
        if (intake == null) return "Đến giờ uống " + drug + " theo đơn của bạn.";
        PatientMealTime meals = meals(own.getOwnerUserId());
        return intake.slots().stream().filter(s -> timeOf(intake, s, meals).equals(at)).findFirst()
                .map(s -> "Uống " + drug + " " + intake.slotText(s) + ".")
                .orElse("Đến giờ uống " + drug + (intake.slots().equals(List.of(Intake.Slot.BEDTIME)) ? " trước khi ngủ."
                        : ". Cách uống: " + intake.mealText() + "."));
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
        LocalDate courseEnd = own.getDispensedAt().atZone(CLINIC_ZONE).toLocalDate()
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
        for (MedicationReminder reminder : reminders.findEnabledAt(now.toString())) {
            PrescriptionItemRepository.MedicationOwnershipView own = items.findMedicationOwnership(reminder.getPrescriptionItemId()).orElse(null);
            if (own == null || own.getOwnerUserId() == null || own.getDispensedAt() == null
                    || !"DISPENSED".equals(own.getPrescriptionStatus())) continue;
            LocalDate courseEnd = own.getDispensedAt().atZone(CLINIC_ZONE).toLocalDate()
                    .plusDays(Math.max(0, own.getDays() - 1));
            if (courseEnd.isBefore(today)) continue;

            OffsetDateTime scheduledAt = today.atTime(reminder.getReminderTime()).atZone(CLINIC_ZONE).toOffsetDateTime();
                if (occurrences.insertPendingIfAbsent(reminder.getId(), scheduledAt) == 0) continue;
                MedicationReminderOccurrence occurrence = occurrences
                    .findByMedicationReminderIdAndScheduledAt(reminder.getId(), scheduledAt)
                    .orElseThrow(() -> new IllegalStateException("Occurrence vừa tạo không tìm thấy"));

            String dedupe = "medication:" + occurrence.getId() + ":1";
            notifications.sendInAppOnce(own.getOwnerUserId(), Notification.Type.MEDICATION_REMINDER,
                    own.getItemId(), message(own, reminder.getReminderTime()),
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
                LocalDate courseEnd = own.getDispensedAt().atZone(CLINIC_ZONE).toLocalDate()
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
                    own.getItemId(), "Nhắc lại: " + message(own, reminder.getReminderTime()),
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
