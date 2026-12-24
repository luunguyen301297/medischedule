package vn.medischedule.pharmacy.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class MedicationReminderDtos {
    private MedicationReminderDtos() {}

    public record ReminderRequest(
            @NotNull(message = "Danh sách giờ nhắc là bắt buộc")
            @Size(max = 8, message = "Tối đa 8 giờ nhắc cho một loại thuốc")
                List<@NotNull(message = "Giờ nhắc không được để trống")
                        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Giờ nhắc dạng HH:mm") String> reminderTimes) {}

    public record ReminderItem(
            Long prescriptionItemId,
            Long appointmentId,
            LocalDate visitDate,
            String drugName,
            String activeIngredient,
            String dosage,
            Short days,
            LocalDate courseEndsOn,
            List<String> reminderTimes,
            boolean enabled,
            /** "Sáng, tối · trước ăn 30 phút"; null khi bác sĩ không ghi dạng cấu trúc. */
            String intakeText,
            /** Giờ gợi ý theo giờ ăn của bệnh nhân; rỗng khi không có cách uống dạng cấu trúc. */
            List<SuggestedTime> suggestedTimes) {}

    public record SuggestedTime(String time, String label) {}

    private static final String HHMM = "^([01]\\d|2[0-3]):[0-5]\\d$";

    public record MealTimes(
            @NotNull(message = "Nhập giờ ăn sáng") @Pattern(regexp = HHMM, message = "Giờ dạng HH:mm") String breakfast,
            @NotNull(message = "Nhập giờ ăn trưa") @Pattern(regexp = HHMM, message = "Giờ dạng HH:mm") String lunch,
            @NotNull(message = "Nhập giờ ăn tối") @Pattern(regexp = HHMM, message = "Giờ dạng HH:mm") String dinner,
            @NotNull(message = "Nhập giờ đi ngủ") @Pattern(regexp = HHMM, message = "Giờ dạng HH:mm") String bedtime) {}

    public record ReminderAction(
            @NotNull(message = "Chọn thao tác")
            @Pattern(regexp = "TAKEN|SNOOZE", message = "Thao tác chỉ nhận TAKEN hoặc SNOOZE") String action,
            Integer snoozeMinutes) {}

    public record ReminderActionResponse(
            Long notificationId,
            String occurrenceState,
            java.time.OffsetDateTime snoozedUntil) {}
}
