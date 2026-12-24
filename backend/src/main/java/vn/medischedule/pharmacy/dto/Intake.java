package vn.medischedule.pharmacy.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** Cách uống một thuốc: buổi uống + quan hệ với bữa ăn. NULL = bác sĩ không ghi dạng cấu trúc (đơn cũ). */
public record Intake(
        @NotEmpty(message = "Chọn buổi uống thuốc") List<@NotNull(message = "Buổi uống không hợp lệ") Slot> slots,
        @NotNull(message = "Chọn cách uống theo bữa ăn") MealRelation relation,
        @Min(value = 0, message = "Số phút từ 0 đến 120")
        @Max(value = 120, message = "Số phút từ 0 đến 120") int minutes) {

    public enum Slot {
        MORNING("sáng"), NOON("trưa"), EVENING("tối"), BEDTIME("trước khi ngủ");

        final String label;

        Slot(String label) {
            this.label = label;
        }
    }

    public enum MealRelation { BEFORE_MEAL, WITH_MEAL, AFTER_MEAL, ANY }

    public Intake {
        slots = slots == null ? null : slots.stream().distinct().sorted(Comparator.nullsFirst(Comparator.naturalOrder())).toList();
        // Số phút chỉ có nghĩa với trước / sau ăn
        if (relation == MealRelation.WITH_MEAL || relation == MealRelation.ANY) minutes = 0;
    }

    public static Intake of(String slots, String relation, Short minutes) {
        if (slots == null || relation == null || minutes == null) return null;
        return new Intake(Arrays.stream(slots.split(",")).map(Slot::valueOf).toList(),
                MealRelation.valueOf(relation), minutes);
    }

    public String slotsCsv() {
        return slots.stream().map(Slot::name).collect(Collectors.joining(","));
    }

    /** "Sáng, tối · trước ăn 30 phút". */
    public String text() {
        String s = slots.stream().map(x -> x.label).collect(Collectors.joining(", "));
        s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        // Chỉ uống trước khi ngủ thì bữa ăn không liên quan
        return slots.equals(List.of(Slot.BEDTIME)) ? s : s + " · " + mealText();
    }

    /** "trước ăn 30 phút", không nêu buổi. */
    public String mealText() {
        return switch (relation) {
            case BEFORE_MEAL -> minutes == 0 ? "ngay trước khi ăn" : "trước ăn " + minutes + " phút";
            case WITH_MEAL -> "trong bữa ăn";
            case AFTER_MEAL -> minutes == 0 ? "ngay sau khi ăn" : "sau ăn " + minutes + " phút";
            case ANY -> "không phụ thuộc bữa ăn";
        };
    }

    /** "trước bữa sáng 30 phút". */
    public String slotText(Slot slot) {
        if (slot == Slot.BEDTIME) return slot.label;
        String meal = "bữa " + slot.label;
        return switch (relation) {
            case BEFORE_MEAL -> minutes == 0 ? "ngay trước " + meal : "trước " + meal + " " + minutes + " phút";
            case WITH_MEAL -> "trong " + meal;
            case AFTER_MEAL -> minutes == 0 ? "ngay sau " + meal : "sau " + meal + " " + minutes + " phút";
            case ANY -> "buổi " + slot.label;
        };
    }

    /** Giờ uống của một buổi, tính từ giờ ăn / giờ ngủ của bệnh nhân. */
    public LocalTime timeOf(Slot slot, LocalTime meal) {
        if (slot == Slot.BEDTIME) return meal;
        return switch (relation) {
            case BEFORE_MEAL -> meal.minusMinutes(minutes);
            case AFTER_MEAL -> meal.plusMinutes(minutes);
            case WITH_MEAL, ANY -> meal;
        };
    }
}
