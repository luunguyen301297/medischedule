package vn.medischedule.schedule.service;

import java.time.LocalDate;
import java.util.Map;

/**
 * Đếm số lịch hẹn đang hoạt động (BOOKED, CHECKED_IN, IN_PROGRESS) của bác sĩ theo (workDate + ":" + workShiftId)
 * để module schedule hiển thị tải buổi trực và cảnh báo điều phối mà không import ngược module booking.
 */
public interface ShiftAppointmentStatsProvider {

    /** Key = workDate (YYYY-MM-DD) + ":" + workShiftId -> số lịch hẹn đang hoạt động của doctorStaffId. */
    Map<String, Integer> activeCountsByShift(Long doctorStaffId, LocalDate from, LocalDate to);

    /** Đếm số lịch hẹn đang hoạt động của một bác sĩ trong đúng (date, workShiftId). */
    int countActiveInShift(Long doctorStaffId, LocalDate date, Long workShiftId);
}
