package vn.medischedule.booking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.patient.dto.PatientDtos.ReceptionPatientRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** Request/response lịch hẹn, tiếp đón check-in, khách vãng lai và hàng đợi phía nhân viên. */
public final class AppointmentDtos {

    private AppointmentDtos() {}

    /**
     * Một dòng danh sách lịch hẹn / tiếp đón. Lịch chưa xếp bác sĩ: startAt, endAt, doctor*, roomName null,
     * giờ lấy theo buổi (workShiftStart/End "HH:mm").
     */
    public record AppointmentRow(Long id, String bookingCode, LocalDate visitDate, Long workShiftId, String workShiftName,
                                 String workShiftStart, String workShiftEnd, OffsetDateTime startAt, OffsetDateTime endAt,
                                 String status, String channel, boolean designated, Long patientId, String patientCode,
                                 String patientName, String phone, String allergyNote, Long doctorUserId, String doctorName,
                                 Long specialtyId, String specialtyName, String roomName, Short queueNumber,
                                 OffsetDateTime checkedInAt, String createdByName, String cancelReason,
                                 OffsetDateTime createdAt, String symptoms, short rescheduleCount,
                                 OffsetDateTime confirmedAt, String confirmedByName, String confirmNote) {

        public AppointmentRow(Long id, String bookingCode, LocalDate visitDate, Long workShiftId, String workShiftName,
                              String workShiftStart, String workShiftEnd, OffsetDateTime startAt, OffsetDateTime endAt,
                              String status, String channel, boolean designated, Long patientId, String patientCode,
                              String patientName, String phone, String allergyNote, Long doctorUserId, String doctorName,
                              Long specialtyId, String specialtyName, String roomName, Short queueNumber,
                              OffsetDateTime checkedInAt, String createdByName, String cancelReason,
                              OffsetDateTime createdAt, String symptoms, short rescheduleCount) {
            this(id, bookingCode, visitDate, workShiftId, workShiftName, workShiftStart, workShiftEnd, startAt, endAt,
                    status, channel, designated, patientId, patientCode, patientName, phone, allergyNote, doctorUserId,
                    doctorName, specialtyId, specialtyName, roomName, queueNumber, checkedInAt, createdByName,
                    cancelReason, createdAt, symptoms, rescheduleCount, null, null, null);
        }
    }

    /**
     * Nhân viên đặt hộ: chọn hồ sơ có sẵn (patientId) hoặc tạo mới (newPatient). doctorUserId null = khách không chỉ định,
     * phòng khám xếp bác sĩ khi check-in; có bác sĩ thì bắt buộc startTime.
     */
    public record StaffBookingRequest(
            @NotNull(message = "Chọn ngày khám") LocalDate date,
            @NotNull(message = "Chọn buổi khám") Long workShiftId,
            Long specialtyId,
            Long doctorUserId,
            LocalTime startTime,
            @NotBlank(message = "Nhập số điện thoại")
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone,
            Long patientId,
            @Valid NewPatient newPatient,
            @Size(max = 500, message = "Mô tả triệu chứng tối đa 500 ký tự") String symptoms) {

        public StaffBookingRequest(LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId,
                                   LocalTime startTime, String phone, Long patientId, NewPatient newPatient) {
            this(date, workShiftId, specialtyId, doctorUserId, startTime, phone, patientId, newPatient, null);
        }
    }

    public record NewPatient(
            @NotBlank(message = "Nhập họ và tên") @Size(max = 120, message = "Họ tên tối đa 120 ký tự") String fullName,
            LocalDate dateOfBirth,
            @Pattern(regexp = "^(Nam|Nữ|Khác)?$", message = "Giới tính: Nam, Nữ hoặc Khác") String gender) {}

    public record CancelRequest(
            @NotBlank(message = "Nhập lý do hủy") @Size(max = 255, message = "Lý do tối đa 255 ký tự") String reason) {}

    public record ConfirmAppointmentRequest(
            @Size(max = 255, message = "Ghi chú xác nhận tối đa 255 ký tự") String note) {}

    /**
     * Lễ tân đổi lịch hẹn hộ khách (trạng thái BOOKED): đổi ngày, buổi, chuyên khoa, bác sĩ + giờ hẹn cụ thể (hoặc bỏ
     * bác sĩ về chờ xếp ca).
     */
    public record StaffRescheduleRequest(
            @NotNull(message = "Chọn ngày khám") LocalDate date,
            @NotNull(message = "Chọn buổi khám") Long workShiftId,
            Long specialtyId,
            Long doctorUserId,
            LocalTime startTime) {}

    /** Check-in lịch hẹn hôm nay: lịch chưa chỉ định bắt buộc doctorUserId + startTime; patient (tùy chọn) cập nhật hồ sơ. */
    public record CheckInRequest(
            Long doctorUserId,
            LocalTime startTime,
            @Valid ReceptionPatientRequest patient) {}

    /** Tiếp nhận khách vãng lai: vào thẳng CHECKED_IN, không chiếm slot giờ hẹn online. */
    public record WalkInRequest(
            @NotNull(message = "Chọn buổi khám") Long workShiftId,
            @NotNull(message = "Chọn bác sĩ khám") Long doctorUserId,
            @NotBlank(message = "Nhập số điện thoại")
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone,
            Long patientId,
            @Valid ReceptionPatientRequest newPatient,
            @Valid ReceptionPatientRequest patientPatch,
            @Size(max = 500, message = "Mô tả triệu chứng tối đa 500 ký tự") String symptoms) {

        public WalkInRequest(Long workShiftId, Long doctorUserId, String phone, Long patientId,
                             ReceptionPatientRequest newPatient, ReceptionPatientRequest patientPatch) {
            this(workShiftId, doctorUserId, phone, patientId, newPatient, patientPatch, null);
        }
    }

    /** Đổi bác sĩ cho bệnh nhân đang CHECKED_IN; lịch đặt trước bắt buộc startTime, WALK_IN không cần startTime. */
    public record ReassignRequest(
            @NotNull(message = "Chọn bác sĩ mới") Long doctorUserId,
            LocalTime startTime) {}

    /** Hành động điều phối / đổi STT thủ công trên hàng đợi chờ (CHECKED_IN). */
    public enum ReorderQueueAction { UP, DOWN, TOP, SET }

    /** Yêu cầu điều phối STT thủ công; targetQueueNumber chỉ bắt buộc khi action = SET. */
    public record ReorderQueueRequest(
            @NotNull(message = "Chọn thao tác điều phối STT") ReorderQueueAction action,
            Short targetQueueNumber) {}

    /** Bác sĩ trực trong buổi kèm thông tin tải ca và cờ cảnh báo quá tải / sắp hết ca (AC-09). */
    public record ShiftDoctorLoad(
            Long userId, String fullName, Long specialtyId, String specialtyName, String roomName,
            int waitingCount, int inProgressCount, int doneCount, int activeTotal, int maxPatients,
            long minutesRemaining, boolean endingSoon, boolean overloaded) {}

    /** Một bệnh nhân trong hàng đợi của bác sĩ; waitedMinutes tính theo giờ máy chủ, callCount/lastCalledAt đồng bộ từ D3. */
    public record QueueItem(
            Long appointmentId, String bookingCode, Short queueNumber, Long patientId, String patientCode,
            String patientName, String phone, String allergyNote, String channel, boolean designated,
            OffsetDateTime startAt, OffsetDateTime checkedInAt, long waitedMinutes, boolean waitWarning,
            String status, String symptoms, int callCount, OffsetDateTime lastCalledAt) {}

    /** Thẻ hàng đợi của một bác sĩ / phòng khám trong một buổi hôm nay. */
    public record DoctorQueueCard(
            Long doctorUserId, String doctorName, Long specialtyId, String specialtyName, String roomName,
            Long workShiftId, String workShiftName, String workShiftStart, String workShiftEnd,
            int waitingCount, int inProgressCount, int doneCount, int noShowCount, List<QueueItem> items) {}

    // ---------- Đặt lịch từ trang chủ ----------

    /** Khách chưa đăng nhập. doctorUserId có = chỉ định bác sĩ, hệ thống tự xếp giờ trống sớm nhất. */
    public record GuestBookingRequest(
            @NotNull(message = "Chọn ngày khám") LocalDate date,
            @NotNull(message = "Chọn buổi khám") Long workShiftId,
            Long specialtyId,
            Long doctorUserId,
            @NotBlank(message = "Nhập họ và tên") @Size(max = 120, message = "Họ tên tối đa 120 ký tự") String fullName,
            @NotBlank(message = "Nhập số điện thoại")
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone,
            @Size(max = 500, message = "Mô tả triệu chứng tối đa 500 ký tự") String symptoms,
            /* Giờ khách chọn khi có bác sĩ; null = tự xếp giờ trống sớm nhất. Không có bác sĩ thì bỏ qua. */
            LocalTime startTime) {

        public GuestBookingRequest(LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId,
                                   String fullName, String phone, String symptoms) {
            this(date, workShiftId, specialtyId, doctorUserId, fullName, phone, symptoms, null);
        }
    }

    /** Bác sĩ đã từng khám (lịch DONE) cho hồ sơ chính của tài khoản; chỉ tên, khoa, ngày (trợ lý AI). */
    public record PastDoctor(Long doctorUserId, String fullName, Long specialtyId, String specialtyName,
                             LocalDate lastVisit) {}

    /** Bệnh nhân đã đăng nhập; other null = đặt cho mình (họ tên, SĐT lấy từ tài khoản). */
    public record PatientBookingRequest(
            @NotNull(message = "Chọn ngày khám") LocalDate date,
            @NotNull(message = "Chọn buổi khám") Long workShiftId,
            Long specialtyId,
            Long doctorUserId,
            @Size(max = 500, message = "Mô tả triệu chứng tối đa 500 ký tự") String symptoms,
            @Valid BookingFor other,
            /* Như GuestBookingRequest.startTime */
            LocalTime startTime,
            /* Kênh đặt từ client (APP / AI / WEB); null mặc định WEB */
            Appointment.Channel channel) {

        public PatientBookingRequest(LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId,
                                     String symptoms, BookingFor other) {
            this(date, workShiftId, specialtyId, doctorUserId, symptoms, other, null, null);
        }

        public PatientBookingRequest(LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId,
                                     String symptoms, BookingFor other, LocalTime startTime) {
            this(date, workShiftId, specialtyId, doctorUserId, symptoms, other, startTime, null);
        }
    }

    /** Người khám khi bệnh nhân đặt cho người khác. */
    public record BookingFor(
            @NotBlank(message = "Nhập họ và tên") @Size(max = 120, message = "Họ tên tối đa 120 ký tự") String fullName,
            // Để trống = người khám không có SĐT: lịch chưa có hồ sơ, liên lạc qua SĐT tài khoản người đặt
            @Pattern(regexp = "^(0\\d{9})?$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone) {}

    /** Kết quả đặt lịch trả cho trang chủ; không lộ id hồ sơ. startAt null = phòng khám xếp bác sĩ và giờ sau. */
    public record WebBookingResponse(String bookingCode, LocalDate visitDate, String workShiftName, String workShiftStart,
                                     String workShiftEnd, OffsetDateTime startAt, String doctorName,
                                     String specialtyName, String patientName, String phone) {}

    // ---------- Khu bệnh nhân: Lịch hẹn của tôi ----------

    /**
     * Một lịch trong "Lịch hẹn của tôi". forSelf: lịch của hồ sơ tài khoản (false = đặt hộ); personKey khớp
     * {@link MyPerson#key()} để lọc theo người khám; patientId null = đặt hộ chưa có hồ sơ. hasRecord chỉ true với hồ sơ
     * thuộc tài khoản có bệnh án đã ký (AC-10).
     * cancellable / cancelDeadline do server tính (TL Action Item 3), web không tự tính giờ. reschedulable = Đã đặt, còn hạn
     * (cùng mốc với hủy) và rescheduleCount &lt; 2; workShiftId / specialtyId / doctorUserId để hộp đổi lịch điền sẵn.
     */
    public record MyAppointment(Long id, String bookingCode, LocalDate visitDate, String workShiftName,
                                String workShiftStart, String workShiftEnd, OffsetDateTime startAt, String status,
                                String channel, boolean designated, BigDecimal designationFee, String doctorName,
                                String specialtyName, String roomName, Short queueNumber, OffsetDateTime checkedInAt,
                                String symptoms, String cancelReason, OffsetDateTime cancelledAt,
                                OffsetDateTime createdAt, Long patientId, String patientName, boolean forSelf,
                                String personKey, boolean hasRecord, boolean cancellable, OffsetDateTime cancelDeadline,
                                Long workShiftId, Long specialtyId, Long doctorUserId, short rescheduleCount,
                                boolean reschedulable, OffsetDateTime confirmedAt, String confirmNote) {

        public MyAppointment(Long id, String bookingCode, LocalDate visitDate, String workShiftName,
                             String workShiftStart, String workShiftEnd, OffsetDateTime startAt, String status,
                             String channel, boolean designated, BigDecimal designationFee, String doctorName,
                             String specialtyName, String roomName, Short queueNumber, OffsetDateTime checkedInAt,
                             String symptoms, String cancelReason, OffsetDateTime cancelledAt,
                             OffsetDateTime createdAt, Long patientId, String patientName, boolean forSelf,
                             String personKey, boolean hasRecord, boolean cancellable, OffsetDateTime cancelDeadline,
                             Long workShiftId, Long specialtyId, Long doctorUserId, short rescheduleCount,
                             boolean reschedulable) {
            this(id, bookingCode, visitDate, workShiftName, workShiftStart, workShiftEnd, startAt, status, channel,
                    designated, designationFee, doctorName, specialtyName, roomName, queueNumber, checkedInAt, symptoms,
                    cancelReason, cancelledAt, createdAt, patientId, patientName, forSelf, personKey, hasRecord,
                    cancellable, cancelDeadline, workShiftId, specialtyId, doctorUserId, rescheduleCount, reschedulable,
                    null, null);
        }
    }

    /** Người khám trong bộ lọc "Lịch hẹn của tôi": bản thân (key "self") trước, rồi từng người được đặt hộ. */
    public record MyPerson(String key, String fullName, boolean forSelf) {}

    /** cancelBeforeHours: số giờ tối thiểu trước giờ hẹn để tự hủy (booking.cancel_before_hours). */
    public record MyAppointments(int cancelBeforeHours, List<MyPerson> people, List<MyAppointment> items) {}

    /**
     * Bệnh nhân đổi lịch: ngày + buổi mới, chuyên khoa / bác sĩ tùy chọn. Có bác sĩ = tự xếp giờ trống sớm nhất như đặt
     * trên web; không bác sĩ = lịch chưa xếp (spec patient-reschedule AC-06, AC-07).
     */
    public record PatientRescheduleRequest(
            @NotNull(message = "Chọn ngày khám") LocalDate date,
            @NotNull(message = "Chọn buổi khám") Long workShiftId,
            Long specialtyId,
            Long doctorUserId) {}

    public record PatientCancelRequest(
            @NotBlank(message = "Nhập lý do hủy") @Size(max = 200, message = "Lý do tối đa 200 ký tự") String reason) {}

    /** Lưới giờ của bác sĩ trong một buổi. */
    public record SlotGrid(String doctorName, String specialtyName, String roomName, int slotMinutes, List<Slot> slots) {}

    public record Slot(LocalTime time, boolean available) {}
}
