package vn.medischedule.schedule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO lịch trực cá nhân bác sĩ, đăng ký đổi ca SWAP và báo bận đột xuất UNAVAILABLE (D4, A3, R3). */
public final class DoctorScheduleDtos {

    private DoctorScheduleDtos() {}

    public record DoctorScheduleOverview(
            Long doctorStaffId,
            Long doctorUserId,
            String doctorName,
            String specialtyName,
            String roomName,
            List<WorkShiftResponse> activeWorkShifts,
            List<DoctorShiftAssignmentItem> assignments,
            List<ShiftRequestItem> requests) {}

    public record DoctorShiftAssignmentItem(
            Long assignmentId,
            LocalDate date,
            Long workShiftId,
            String workShiftName,
            LocalTime startTime,
            LocalTime endTime,
            String color,
            String roomName,
            String specialtyName,
            int activeAppointmentCount,
            boolean modifiable,
            ShiftRequestItem latestRequest) {}

    public record ShiftRequestItem(
            Long id,
            String type,
            String status,
            Long doctorStaffId,
            Long doctorUserId,
            String doctorName,
            String specialtyName,
            String roomName,
            LocalDate workDate,
            Long workShiftId,
            String workShiftName,
            LocalTime workShiftStart,
            LocalTime workShiftEnd,
            LocalDate targetWorkDate,
            Long targetWorkShiftId,
            String targetWorkShiftName,
            LocalTime targetWorkShiftStart,
            LocalTime targetWorkShiftEnd,
            Long targetDoctorStaffId,
            Long targetDoctorUserId,
            String targetDoctorName,
            String reason,
            String decisionNote,
            String handledByName,
            OffsetDateTime handledAt,
            OffsetDateTime createdAt,
            int affectedAppointments) {}

    public record SwapCandidateDoctor(
            Long userId,
            Long staffId,
            String fullName,
            String specialtyName) {}

    public record CreateSwapRequest(
            @NotNull(message = "Chọn ngày trực gốc") LocalDate sourceDate,
            @NotNull(message = "Chọn ca trực gốc") Long sourceWorkShiftId,
            @NotNull(message = "Chọn ngày muốn đổi sang") LocalDate targetDate,
            @NotNull(message = "Chọn ca muốn đổi sang") Long targetWorkShiftId,
            /** NULL = đổi sang ca trống; có giá trị = hoán đổi với bác sĩ đang trực ở ca đích. */
            Long targetDoctorUserId,
            @NotBlank(message = "Nhập lý do xin đổi ca")
            @Size(max = 255, message = "Lý do tối đa 255 ký tự") String reason) {}

    public record CreateUnavailableRequest(
            @NotNull(message = "Chọn ngày báo bận") LocalDate workDate,
            @NotNull(message = "Chọn ca báo bận") Long workShiftId,
            @NotBlank(message = "Nhập lý do báo bận đột xuất")
            @Size(max = 255, message = "Lý do tối đa 255 ký tự") String reason) {}

    public record AdminShiftDecisionRequest(
            @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {}

    public record HandleUnavailableRequest(
            boolean force,
            @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {}
}
