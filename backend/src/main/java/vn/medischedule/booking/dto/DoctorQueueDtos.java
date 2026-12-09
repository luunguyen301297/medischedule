package vn.medischedule.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.medischedule.booking.dto.AppointmentDtos.ShiftDoctorLoad;
import vn.medischedule.booking.dto.AppointmentDtos.Slot;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO hàng đợi phòng khám phía bác sĩ và màn hình gọi số công khai (D3). */
public final class DoctorQueueDtos {

    private DoctorQueueDtos() {}

    public record ShiftOption(Long workShiftId, String name, String startTime, String endTime) {}

    public record DoctorQueueItem(
            Long appointmentId, String bookingCode, LocalDate visitDate, Short queueNumber,
            Long patientId, String patientCode, String patientName, String phone, String allergyNote,
            String channel, boolean designated, OffsetDateTime startAt, OffsetDateTime checkedInAt,
            OffsetDateTime startedAt, OffsetDateTime finishedAt, short callCount, OffsetDateTime lastCalledAt,
            String status, String symptoms, Long workShiftId, String workShiftName,
            String roomName, Long specialtyId, String specialtyName, boolean hasSignedRecord) {}

    public record DoctorQueueBoard(
            LocalDate date, Long doctorUserId, Long doctorStaffId, String doctorName,
            String specialtyName, List<ShiftOption> shifts,
            int waitingCount, int inProgressCount, int doneCount, int noShowCount,
            List<DoctorQueueItem> items) {}

    public record DoctorTransferRequest(
            @NotNull(message = "Chọn bác sĩ đích") Long doctorUserId,
            LocalTime startTime,
            @NotBlank(message = "Nhập lý do chuyển phòng")
            @Size(max = 255, message = "Lý do tối đa 255 ký tự") String reason) {}

    public record TransferDoctorOption(ShiftDoctorLoad doctor, List<Slot> availableSlots) {}

    public record TransferOptionsResponse(
            Long appointmentId, String channel, Long workShiftId, String workShiftName,
            List<TransferDoctorOption> doctors) {}

    /** Thông tin lượt khám tối thiểu cho module emr / pharmacy dùng qua service (không đọc repository booking). */
    public record DoctorVisitContext(
            Long appointmentId, String bookingCode, Long patientId, Long doctorStaffId, Long doctorUserId,
            String doctorName, LocalDate visitDate, Long workShiftId, String workShiftName,
            Long specialtyId, String specialtyName, String roomName, Short queueNumber,
            String status, String symptoms, OffsetDateTime startedAt, OffsetDateTime finishedAt) {}

    public record QueueDisplayEntry(
            Long appointmentId, Short queueNumber, String patientName, String patientCode,
            String status, short callCount, OffsetDateTime lastCalledAt,
            Long roomId, String roomName, Long specialtyId, String specialtyName, String doctorName) {}

    public record QueueDisplaySnapshot(
            OffsetDateTime updatedAt,
            QueueDisplayEntry latestCalled,
            List<QueueDisplayEntry> calling,
            List<QueueDisplayEntry> waiting) {}
}
