package vn.medischedule.booking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.dto.AppointmentDtos.CancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.CheckInRequest;
import vn.medischedule.booking.dto.AppointmentDtos.DoctorQueueCard;
import vn.medischedule.booking.dto.AppointmentDtos.NewPatient;
import vn.medischedule.booking.dto.AppointmentDtos.QueueItem;
import vn.medischedule.booking.dto.AppointmentDtos.ReassignRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ShiftDoctorLoad;
import vn.medischedule.booking.dto.AppointmentDtos.Slot;
import vn.medischedule.booking.dto.AppointmentDtos.SlotGrid;
import vn.medischedule.booking.dto.AppointmentDtos.StaffBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.WalkInRequest;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.AppointmentRowView;
import vn.medischedule.booking.repository.AppointmentRepository.DoctorShiftCountView;
import vn.medischedule.booking.repository.AppointmentRepository.QueueRowView;
import vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.schedule.dto.ScheduleDtos.ClinicShift;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.WorkScheduleService;
import vn.medischedule.system.service.SystemSettingService;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lịch hẹn phía nhân viên (ADMIN, RECEPTIONIST): danh sách, lưới giờ, đặt hộ, hủy.
 * Ca khám (bảng shift) sinh lười từ phân ca làm việc khi có lịch đầu tiên. Thiết kế: docs/design/admin-booking-tech-design.md
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AppointmentService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Đặt được hôm nay → hôm nay + 6, giống form đặt lịch của khách. */
    static final int DAYS_AHEAD = 6;
    static final int MAX_LIST_DAYS = 31;
    static final int MAX_PAGE_SIZE = 100;
    static final String MAX_PENDING_KEY = "booking.max_pending_per_phone";
    static final int MAX_PENDING_DEFAULT = 2;
    static final String WAIT_WARNING_KEY = "queue.wait_warning_minutes";
    static final int WAIT_WARNING_DEFAULT = 30;
    static final long ENDING_SOON_MINUTES = 30;
    /** Bỏ 0/O, 1/I cho khách đọc mã qua điện thoại (GĐ-08). */
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppointmentRepository appointments;
    private final WorkScheduleService schedule;
    private final ClinicCatalogService catalog;
    private final PatientService patients;
    private final SystemSettingService settings;

    /** Đổi được trong test. */
    Clock clock = Clock.system(CLINIC_ZONE);

    // ---------- Danh sách ----------

    @Transactional(readOnly = true)
    public Page<AppointmentRow> list(LocalDate from, LocalDate to, Long doctorUserId, String status, String q,
                                     int page, int size) {
        return list(from, to, null, doctorUserId, status, q, page, size);
    }

    @Transactional(readOnly = true)
    public Page<AppointmentRow> list(LocalDate from, LocalDate to, Long workShiftId, Long doctorUserId, String status,
                                     String q, int page, int size) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from == null ? today : from;
        LocalDate end = to == null ? start : to;
        if (end.isBefore(start)) {
            throw ApiException.badRequest("RANGE_INVALID", "Ngày kết thúc phải sau ngày bắt đầu");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_LIST_DAYS) {
            throw ApiException.badRequest("RANGE_TOO_LONG", "Chỉ xem tối đa %d ngày một lần".formatted(MAX_LIST_DAYS));
        }
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !isStatus(st)) {
            throw ApiException.badRequest("STATUS_INVALID", "Trạng thái không hợp lệ");
        }
        String term = q == null ? "" : q.trim();
        String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String prefix = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String code = term.toUpperCase(Locale.ROOT);
        long doctor = doctorUserId == null ? 0 : doctorUserId;
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int pageNo = Math.max(page, 0);
        long offset = (long) pageNo * pageSize;
        List<AppointmentRow> rows;
        long total;
        if (workShiftId == null) {
            rows = appointments.searchRows(start, end, doctor, st, term, like, prefix, code, pageSize, offset)
                    .stream().map(AppointmentService::toRow).toList();
            total = appointments.countRows(start, end, doctor, st, term, like, prefix, code);
        } else {
            rows = appointments.searchRowsByShift(start, end, workShiftId, doctor, st, term, like, prefix, code, pageSize, offset)
                    .stream().map(AppointmentService::toRow).toList();
            total = appointments.countRowsByShift(start, end, workShiftId, doctor, st, term, like, prefix, code);
        }
        return new PageImpl<>(rows, PageRequest.of(pageNo, pageSize), total);
    }

    // ---------- Lưới giờ ----------

    @Transactional(readOnly = true)
    public SlotGrid slots(LocalDate date, Long workShiftId, Long doctorUserId) {
        return slots(date, workShiftId, doctorUserId, false);
    }

    @Transactional(readOnly = true)
    public SlotGrid slots(LocalDate date, Long workShiftId, Long doctorUserId, boolean includeCurrent) {
        Context c = context(date, workShiftId, doctorUserId);
        ClinicShift shift = schedule.findClinicShift(c.doctor.staffId(), date, workShiftId)
                .orElseGet(() -> WorkScheduleService.plannedClinicShift(c.workShift, c.doctor.roomId(),
                        c.doctor.slotMinutes()));
        String roomName = c.doctor.roomName();
        if (!shift.roomId().equals(c.doctor.roomId())) {
            roomName = null; // ca khám đã lưu ở phòng khác phòng hiện tại của khoa; web ẩn tên phòng
        }
        Set<LocalTime> taken = takenTimes(c.doctor.staffId(), date);
        LocalTime now = LocalTime.now(clock);
        boolean today = date.equals(LocalDate.now(clock));
        List<Slot> slots = new ArrayList<>();
        for (LocalTime t : grid(shift)) {
            if (today && !slotSelectableToday(t, shift.slotMinutes(), now, includeCurrent)) {
                continue;
            }
            slots.add(new Slot(t, !taken.contains(t)));
        }
        return new SlotGrid(c.doctor.fullName(), c.doctor.specialtyName(), roomName, shift.slotMinutes(), slots);
    }

    // ---------- Đặt hộ ----------

    /**
     * Có bác sĩ = lịch chỉ định: bắt buộc giờ trống trong ca khám (sinh lười). Không bác sĩ = chỉ ngày + buổi (+ chuyên
     * khoa), phòng khám xếp bác sĩ và giờ khi check-in (AC-24, AC-25).
     */
    public AppointmentRow createByStaff(Long staffUserId, StaffBookingRequest req) {
        String phone = req.phone().trim();
        NewPatient np = req.newPatient();
        if (req.patientId() == null && np == null) {
            throw ApiException.badRequest("PATIENT_REQUIRED", "Chọn hồ sơ bệnh nhân hoặc nhập thông tin người khám");
        }
        Appointment a = new Appointment();
        a.setVisitDate(req.date());
        a.setWorkShiftId(req.workShiftId());

        if (req.doctorUserId() != null) {
            if (req.startTime() == null) {
                throw ApiException.badRequest("SLOT_REQUIRED", "Chọn giờ khám với bác sĩ đã chỉ định");
            }
            Context c = context(req.date(), req.workShiftId(), req.doctorUserId());
            ClinicShift shift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), req.date(), c.workShift,
                    c.doctor.roomId(), c.doctor.slotMinutes());
            LocalTime time = req.startTime().truncatedTo(ChronoUnit.MINUTES);
            boolean today = req.date().equals(LocalDate.now(clock));
            if (!grid(shift).contains(time) || (today && !time.isAfter(LocalTime.now(clock)))) {
                throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ, vui lòng chọn lại");
            }
            if (appointments.countScheduledInShift(shift.id()) >= shift.maxPatients()) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Buổi khám này đã kín lịch");
            }
            a.setShiftId(shift.id());
            a.setDoctorId(c.doctor.staffId());
            a.setSpecialtyId(c.doctor.specialtyId());
            a.setStartAt(req.date().atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime());
            a.setDesignated(true);
        } else {
            WorkShiftResponse ws = checkDateAndShift(req.date(), req.workShiftId());
            if (req.date().equals(LocalDate.now(clock)) && !ws.endTime().isAfter(LocalTime.now(clock))) {
                throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
            }
            if (req.specialtyId() != null && catalog.activeSpecialtyOptions().stream()
                    .noneMatch(o -> o.id().equals(req.specialtyId()))) {
                throw ApiException.badRequest("SPECIALTY_INVALID", "Chuyên khoa không còn hoạt động");
            }
            a.setSpecialtyId(req.specialtyId());
        }

        appointments.lockPhone(phone);
        int maxPending = settings.intValue(MAX_PENDING_KEY, MAX_PENDING_DEFAULT);
        if (appointments.countByBookerPhoneAndStatus(phone, Appointment.Status.BOOKED) >= maxPending) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_PENDING",
                    "Số điện thoại này đã có %d lịch đang chờ khám".formatted(maxPending));
        }

        PatientLite patient;
        if (req.patientId() != null) {
            patient = patients.requireActive(req.patientId());
            if (!phone.equals(patient.phone())) {
                throw ApiException.badRequest("PATIENT_PHONE_MISMATCH", "Hồ sơ đã chọn không thuộc số điện thoại này");
            }
        } else {
            // Đã giữ khóa theo SĐT (lockPhone) nên hai request cùng khách không tạo hai hồ sơ
            patient = patients.findOrCreateAtReception(np.fullName(), phone, np.dateOfBirth(), np.gender());
        }

        a.setBookingCode(newBookingCode());
        a.setPatientId(patient.id());
        a.setBookerPhone(phone);
        a.setChannel(Appointment.Channel.STAFF);
        a.setCreatedByUserId(staffUserId);
        a = saveFlushCatchingSlotTaken(a);
        return row(a.getId());
    }

    /**
     * Tạo lịch hẹn chỉ định bác sĩ từ yêu cầu đặt bác sĩ (AC-22): khi chọn tạo hồ sơ mới (patientId == null) thì tạo
     * hồ sơ độc lập, không tự gộp hay ghi đè hồ sơ cũ cùng SĐT.
     */
    public AppointmentRow createFromDoctorRequest(Long staffUserId, StaffBookingRequest req) {
        if (req.doctorUserId() == null || req.startTime() == null) {
            throw ApiException.badRequest("SLOT_REQUIRED", "Chọn bác sĩ và giờ khám để xếp lịch");
        }
        String phone = req.phone().trim();
        NewPatient np = req.newPatient();
        if (req.patientId() == null && np == null) {
            throw ApiException.badRequest("PATIENT_REQUIRED", "Chọn hồ sơ bệnh nhân hoặc nhập thông tin tạo hồ sơ mới");
        }
        Context c = context(req.date(), req.workShiftId(), req.doctorUserId());
        ClinicShift shift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), req.date(), c.workShift,
                c.doctor.roomId(), c.doctor.slotMinutes());
        LocalTime time = req.startTime().truncatedTo(ChronoUnit.MINUTES);
        boolean today = req.date().equals(LocalDate.now(clock));
        if (!grid(shift).contains(time) || (today && !time.isAfter(LocalTime.now(clock)))) {
            throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ, vui lòng chọn lại");
        }
        if (appointments.countScheduledInShift(shift.id()) >= shift.maxPatients()) {
            throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Buổi khám này đã kín lịch");
        }

        appointments.lockPhone(phone);
        int maxPending = settings.intValue(MAX_PENDING_KEY, MAX_PENDING_DEFAULT);
        if (appointments.countByBookerPhoneAndStatus(phone, Appointment.Status.BOOKED) >= maxPending) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_PENDING",
                    "Số điện thoại này đã có %d lịch đang chờ khám".formatted(maxPending));
        }

        PatientLite patient;
        if (req.patientId() != null) {
            patient = patients.requireActive(req.patientId());
            if (!phone.equals(patient.phone())) {
                throw ApiException.badRequest("PATIENT_PHONE_MISMATCH", "Hồ sơ đã chọn không thuộc số điện thoại này");
            }
        } else {
            patient = patients.createAtReception(np.fullName(), phone, np.dateOfBirth(), np.gender());
        }

        Appointment a = new Appointment();
        a.setBookingCode(newBookingCode());
        a.setPatientId(patient.id());
        a.setBookerPhone(phone);
        a.setVisitDate(req.date());
        a.setWorkShiftId(req.workShiftId());
        a.setSpecialtyId(c.doctor.specialtyId());
        a.setShiftId(shift.id());
        a.setDoctorId(c.doctor.staffId());
        a.setStartAt(req.date().atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime());
        a.setDesignated(true);
        a.setChannel(Appointment.Channel.STAFF);
        a.setCreatedByUserId(staffUserId);
        a = saveFlushCatchingSlotTaken(a);
        return row(a.getId());
    }

    // ---------- Tiếp đón Check-in, Vãng lai, Không đến, Hàng đợi ----------

    /**
     * Check-in lịch hẹn của hôm nay: cấp STT tăng dần theo ca bác sĩ; nếu lịch chưa chỉ định bác sĩ thì gán bác sĩ + giờ
     * trống ngay lúc check-in (designated vẫn là false — GĐ-02). Thứ tự khóa cố định: appointment → shift.
     */
    public AppointmentRow checkIn(Long id, CheckInRequest req) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CHECKIN_ELIGIBLE",
                    "Chỉ check-in được lịch hẹn đang ở trạng thái Đã đặt");
        }
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(a.getVisitDate())) {
            throw ApiException.badRequest("NOT_TODAY", "Chỉ check-in được lịch hẹn của ngày hôm nay");
        }
        LocalTime nowTime = LocalTime.now(clock);
        WorkShiftResponse shiftInfo = schedule.shiftInfo(a.getWorkShiftId());
        if (!shiftInfo.endTime().isAfter(nowTime)) {
            throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
        }

        Long shiftId;
        if (a.getDoctorId() == null) {
            if (req == null || req.doctorUserId() == null) {
                throw ApiException.badRequest("DOCTOR_REQUIRED", "Chọn bác sĩ trực để xếp cho lịch chưa chỉ định");
            }
            if (req.startTime() == null) {
                throw ApiException.badRequest("SLOT_REQUIRED", "Chọn một giờ trống trong ca của bác sĩ");
            }
            Context c = context(today, a.getWorkShiftId(), req.doctorUserId());
            ClinicShift shift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), today, c.workShift,
                    c.doctor.roomId(), c.doctor.slotMinutes());
            LocalTime time = req.startTime().truncatedTo(ChronoUnit.MINUTES);
            if (!grid(shift).contains(time) || !slotSelectableToday(time, shift.slotMinutes(), nowTime, true)) {
                throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ hoặc đã qua, vui lòng chọn lại");
            }
            if (appointments.countScheduledInShift(shift.id()) >= shift.maxPatients()) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Buổi khám của bác sĩ đã kín lịch hẹn");
            }
            shiftId = shift.id();
            a.setShiftId(shiftId);
            a.setDoctorId(c.doctor.staffId());
            a.setSpecialtyId(c.doctor.specialtyId());
            a.setStartAt(today.atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime());
            a.setDesignated(false);
        } else {
            shiftId = schedule.lockClinicShift(a.getShiftId()).id();
        }

        if (req != null && req.patient() != null) {
            patients.updateAtReception(a.getPatientId(), req.patient());
        }

        short nextQueue = (short) (appointments.maxQueueNumber(shiftId) + 1);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setCheckedInAt(OffsetDateTime.now(clock));
        a.setQueueNumber(nextQueue);
        saveFlushCatchingSlotTaken(a);
        return row(id);
    }

    /**
     * Tiếp nhận khách vãng lai tại quầy: vào thẳng trạng thái CHECKED_IN và cấp STT trong ca bác sĩ, không chiếm ô giờ
     * hẹn online (AC-09) và không áp giới hạn lịch đặt trước theo SĐT (AC-10).
     */
    public AppointmentRow walkIn(Long staffUserId, WalkInRequest req) {
        String phone = req.phone().trim();
        if (req.patientId() == null && req.newPatient() == null) {
            throw ApiException.badRequest("PATIENT_REQUIRED", "Chọn hồ sơ bệnh nhân hoặc nhập thông tin tạo hồ sơ mới");
        }
        LocalDate today = LocalDate.now(clock);
        LocalTime nowTime = LocalTime.now(clock);
        Context c = context(today, req.workShiftId(), req.doctorUserId());
        if (!c.workShift.endTime().isAfter(nowTime)) {
            throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
        }
        ClinicShift shift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), today, c.workShift,
                c.doctor.roomId(), c.doctor.slotMinutes());

        PatientLite patient;
        if (req.patientId() != null) {
            patient = patients.requireActive(req.patientId());
            if (!phone.equals(patient.phone())) {
                throw ApiException.badRequest("PATIENT_PHONE_MISMATCH", "Hồ sơ đã chọn không thuộc số điện thoại này");
            }
            if (req.patientPatch() != null) {
                patient = patients.updateAtReception(req.patientId(), req.patientPatch());
            }
        } else {
            if (!phone.equals(req.newPatient().phone().trim())) {
                throw ApiException.badRequest("PATIENT_PHONE_MISMATCH", "Số điện thoại hồ sơ mới không khớp");
            }
            patient = patients.createAtReceptionFull(req.newPatient());
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        short nextQueue = (short) (appointments.maxQueueNumber(shift.id()) + 1);

        Appointment a = new Appointment();
        a.setBookingCode(newBookingCode());
        a.setPatientId(patient.id());
        a.setBookerPhone(phone);
        a.setVisitDate(today);
        a.setWorkShiftId(req.workShiftId());
        a.setSpecialtyId(c.doctor.specialtyId());
        a.setShiftId(shift.id());
        a.setDoctorId(c.doctor.staffId());
        a.setStartAt(now);
        a.setDesignated(false);
        a.setChannel(Appointment.Channel.WALK_IN);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setQueueNumber(nextQueue);
        a.setCheckedInAt(now);
        a.setCreatedByUserId(staffUserId);
        a = saveFlushCatchingSlotTaken(a);
        return row(a.getId());
    }

    /** Đánh dấu Không đến khi đã tới hoặc qua mốc giờ hẹn / đầu buổi khám (AC-13, AC-14). */
    public AppointmentRow markNoShow(Long id) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_NOSHOW_ELIGIBLE",
                    "Chỉ đánh dấu Không đến cho lịch đang ở trạng thái Đã đặt");
        }
        LocalDate today = LocalDate.now(clock);
        if (a.getVisitDate().isAfter(today)) {
            throw ApiException.badRequest("TOO_EARLY_FOR_NOSHOW",
                    "Chưa tới ngày khám, nếu khách báo hủy sớm hãy dùng chức năng Hủy lịch");
        }
        if (a.getVisitDate().equals(today)) {
            if (a.getStartAt() != null) {
                if (OffsetDateTime.now(clock).isBefore(a.getStartAt())) {
                    throw ApiException.badRequest("TOO_EARLY_FOR_NOSHOW",
                            "Chưa tới giờ hẹn, nếu khách báo hủy sớm hãy dùng chức năng Hủy lịch");
                }
            } else {
                WorkShiftResponse ws = schedule.shiftInfo(a.getWorkShiftId());
                if (LocalTime.now(clock).isBefore(ws.startTime())) {
                    throw ApiException.badRequest("TOO_EARLY_FOR_NOSHOW",
                            "Buổi khám chưa bắt đầu, nếu khách báo hủy sớm hãy dùng chức năng Hủy lịch");
                }
            }
        }
        a.setStatus(Appointment.Status.NO_SHOW);
        appointments.flush();
        return row(id);
    }

    // ---------- Hủy ----------

    /** Hủy lịch Đã đặt hoặc Đã check-in (khách chờ lâu/bận xin về — AC-15). */
    public AppointmentRow cancel(Long id, CancelRequest req) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED && a.getStatus() != Appointment.Status.CHECKED_IN) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CANCELLABLE",
                    "Chỉ hủy được lịch đang ở trạng thái Đã đặt hoặc Đã check-in");
        }
        a.setStatus(Appointment.Status.CANCELLED);
        a.setCancelReason(req.reason().trim());
        appointments.flush();
        return row(id);
    }

    /** Đổi bác sĩ cùng buổi hôm nay cho bệnh nhân đang CHECKED_IN; cấp STT mới ở cuối hàng đợi bác sĩ đích (AC-19, AC-20). */
    public AppointmentRow reassignDoctor(Long id, ReassignRequest req) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lượt khám không tồn tại"));
        LocalDate today = LocalDate.now(clock);
        if (a.getStatus() != Appointment.Status.CHECKED_IN || !today.equals(a.getVisitDate())) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_REASSIGNABLE",
                    "Chỉ đổi được bác sĩ cho bệnh nhân đang chờ khám (Đã check-in) của hôm nay");
        }
        LocalTime nowTime = LocalTime.now(clock);
        Context c = context(today, a.getWorkShiftId(), req.doctorUserId());
        if (!c.workShift.endTime().isAfter(nowTime)) {
            throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
        }
        if (c.doctor.staffId().equals(a.getDoctorId())) {
            throw ApiException.badRequest("SAME_DOCTOR", "Bệnh nhân đang nằm trong hàng đợi của bác sĩ này");
        }
        ClinicShift targetShift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), today, c.workShift,
                c.doctor.roomId(), c.doctor.slotMinutes());

        if (a.getChannel() != Appointment.Channel.WALK_IN) {
            if (req.startTime() == null) {
                throw ApiException.badRequest("SLOT_REQUIRED", "Chọn một giờ trống trong ca của bác sĩ mới");
            }
            LocalTime time = req.startTime().truncatedTo(ChronoUnit.MINUTES);
            if (!grid(targetShift).contains(time) || !slotSelectableToday(time, targetShift.slotMinutes(), nowTime, true)) {
                throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ hoặc đã qua, vui lòng chọn lại");
            }
            if (appointments.countScheduledInShift(targetShift.id()) >= targetShift.maxPatients()) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Ca khám của bác sĩ mới đã kín chỗ hẹn");
            }
            a.setStartAt(today.atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime());
        } else {
            a.setStartAt(OffsetDateTime.now(clock));
        }

        short nextQueue = (short) (appointments.maxQueueNumber(targetShift.id()) + 1);
        a.setShiftId(targetShift.id());
        a.setDoctorId(c.doctor.staffId());
        a.setSpecialtyId(c.doctor.specialtyId());
        a.setQueueNumber(nextQueue);
        saveFlushCatchingSlotTaken(a);
        return row(id);
    }

    /** Bác sĩ đang trực trong buổi kèm số lượng chờ, sức chứa và cờ cảnh báo quá tải / sắp hết ca (AC-09, O(1) SQL). */
    @Transactional(readOnly = true)
    public List<ShiftDoctorLoad> shiftDoctors(LocalDate date, Long workShiftId, Long specialtyId) {
        LocalDate targetDate = date == null ? LocalDate.now(clock) : date;
        WorkShiftResponse ws = schedule.shiftInfo(workShiftId);
        List<DoctorOption> doctorsOnShift = schedule.doctorsOnShift(targetDate, workShiftId, specialtyId);
        if (doctorsOnShift.isEmpty()) {
            return List.of();
        }
        Map<Long, BookingDoctorInfo> bookableByUser = catalog.bookingDoctorsByUser();
        Map<Long, ClinicShift> savedShiftsByStaff = schedule.clinicShiftsByDoctor(targetDate, workShiftId);
        Map<Long, String> roomNames = catalog.roomNamesById();
        Map<Long, DoctorShiftCountView> counts = appointments.findDoctorShiftCounts(targetDate, workShiftId).stream()
                .collect(Collectors.toMap(DoctorShiftCountView::getDoctorUserId, Function.identity()));

        boolean isToday = targetDate.equals(LocalDate.now(clock));
        LocalTime nowTime = LocalTime.now(clock);
        long shiftSeconds = Math.max(0, ChronoUnit.SECONDS.between(ws.startTime(), ws.endTime()));
        long secondsRemaining = isToday ? ChronoUnit.SECONDS.between(nowTime, ws.endTime()) : shiftSeconds;
        long minutesRemaining = secondsRemaining <= 0 ? 0 : (secondsRemaining + 59) / 60;
        boolean endingSoon = isToday && secondsRemaining > 0 && minutesRemaining <= ENDING_SOON_MINUTES;

        List<ShiftDoctorLoad> result = new ArrayList<>();
        for (DoctorOption d : doctorsOnShift) {
            String roomName = null;
            int maxPatients = 0;
            BookingDoctorInfo info = bookableByUser.get(d.userId());
            if (info != null) {
                ClinicShift cs = savedShiftsByStaff.getOrDefault(info.staffId(),
                        WorkScheduleService.plannedClinicShift(ws, info.roomId(), info.slotMinutes()));
                roomName = roomNames.getOrDefault(cs.roomId(), info.roomName());
                maxPatients = cs.maxPatients();
            }
            DoctorShiftCountView c = counts.get(d.userId());
            int waiting = c == null ? 0 : c.getWaitingCount();
            int inProg = c == null ? 0 : c.getInProgressCount();
            int done = c == null ? 0 : c.getDoneCount();
            int activeTotal = c == null ? 0 : c.getActiveTotal();
            boolean overloaded = maxPatients > 0 && activeTotal >= maxPatients;
            result.add(new ShiftDoctorLoad(d.userId(), d.fullName(), d.specialtyId(), d.specialtyName(), roomName,
                    waiting, inProg, done, activeTotal, maxPatients, minutesRemaining, endingSoon, overloaded));
        }
        return result;
    }

    /** Bảng hàng đợi hôm nay theo từng ca bác sĩ; waitedMinutes tính theo đồng hồ máy chủ, gom truy vấn O(1) SQL (AC-16..18). */
    @Transactional(readOnly = true)
    public List<DoctorQueueCard> queue(Long workShiftId, Long specialtyId) {
        LocalDate today = LocalDate.now(clock);
        Instant now = clock.instant();
        int warnThreshold = settings.intValue(WAIT_WARNING_KEY, WAIT_WARNING_DEFAULT);
        long wsFilter = workShiftId == null ? 0L : workShiftId;
        long spFilter = specialtyId == null ? 0L : specialtyId;

        record CardKey(Long workShiftId, Long doctorUserId) {}
        Map<CardKey, DoctorQueueCard> cards = new LinkedHashMap<>();

        List<WorkShiftResponse> shiftsToday = workShiftId != null
                ? List.of(schedule.shiftInfo(workShiftId))
                : schedule.activeShifts();
        Map<Long, Set<Long>> assignedByShift = schedule.assignedUserIdsByShift(today);
        Map<Long, BookingDoctorInfo> bookableByUser = catalog.bookingDoctorsByUser();
        Map<String, ClinicShift> savedShifts = schedule.clinicShiftsOnDate(today);
        Map<Long, String> roomNames = catalog.roomNamesById();
        List<DoctorOption> allDoctors = catalog.doctorOptions();

        for (WorkShiftResponse ws : shiftsToday) {
            Set<Long> assignedUsers = assignedByShift.getOrDefault(ws.id(), Set.of());
            if (assignedUsers.isEmpty()) {
                continue;
            }
            for (DoctorOption d : allDoctors) {
                if (!assignedUsers.contains(d.userId())) {
                    continue;
                }
                BookingDoctorInfo info = bookableByUser.get(d.userId());
                if (info == null || (specialtyId != null && !specialtyId.equals(info.specialtyId()))) {
                    continue;
                }
                ClinicShift saved = savedShifts.get(ws.id() + ":" + info.staffId());
                String actualRoom = saved == null ? info.roomName() : roomNames.getOrDefault(saved.roomId(), info.roomName());
                cards.put(new CardKey(ws.id(), d.userId()), new DoctorQueueCard(
                        d.userId(), d.fullName(), info.specialtyId(), info.specialtyName(), actualRoom,
                        ws.id(), ws.name(), ws.startTime().toString().substring(0, 5),
                        ws.endTime().toString().substring(0, 5), 0, 0, 0, new ArrayList<>()));
            }
        }

        for (QueueRowView r : appointments.findQueueRows(today, wsFilter, spFilter)) {
            CardKey key = new CardKey(r.getWorkShiftId(), r.getDoctorUserId());
            DoctorQueueCard card = cards.get(key);
            if (card == null) {
                card = new DoctorQueueCard(
                        r.getDoctorUserId(), r.getDoctorName(), r.getSpecialtyId(), r.getSpecialtyName(), r.getRoomName(),
                        r.getWorkShiftId(), r.getWorkShiftName(), r.getWorkShiftStart(), r.getWorkShiftEnd(),
                        0, 0, 0, new ArrayList<>());
                cards.put(key, card);
            } else if (r.getRoomName() != null && !r.getRoomName().equals(card.roomName())) {
                // Ưu tiên tên phòng thực tế của ca khám (shift) đã mở nếu khác phòng mặc định hiện tại của khoa
                card = new DoctorQueueCard(
                        card.doctorUserId(), card.doctorName(), card.specialtyId(), card.specialtyName(), r.getRoomName(),
                        card.workShiftId(), card.workShiftName(), card.workShiftStart(), card.workShiftEnd(),
                        0, 0, 0, card.items());
                cards.put(key, card);
            }
            long waited = r.getCheckedInAt() == null ? 0
                    : Math.max(0, ChronoUnit.MINUTES.between(r.getCheckedInAt(), now));
            boolean waiting = Appointment.Status.CHECKED_IN.name().equals(r.getStatus());
            boolean warn = waiting && waited > warnThreshold;
            card.items().add(new QueueItem(
                    r.getAppointmentId(), r.getBookingCode(), r.getQueueNumber(), r.getPatientId(), r.getPatientCode(),
                    r.getPatientName(), r.getPhone(), r.getAllergyNote(), r.getChannel(),
                    Boolean.TRUE.equals(r.getDesignated()), clinicTime(r.getStartAt()), clinicTime(r.getCheckedInAt()),
                    waited, warn, r.getStatus()));
        }

        return cards.values().stream().map(c -> {
            int w = (int) c.items().stream().filter(i -> "CHECKED_IN".equals(i.status())).count();
            int ip = (int) c.items().stream().filter(i -> "IN_PROGRESS".equals(i.status())).count();
            int dn = (int) c.items().stream().filter(i -> "DONE".equals(i.status())).count();
            return new DoctorQueueCard(c.doctorUserId(), c.doctorName(), c.specialtyId(), c.specialtyName(),
                    c.roomName(), c.workShiftId(), c.workShiftName(), c.workShiftStart(), c.workShiftEnd(),
                    w, ip, dn, List.copyOf(c.items()));
        }).toList();
    }

    // ---------- Nội bộ ----------

    private record Context(WorkShiftResponse workShift, BookingDoctorInfo doctor) {}

    /** Kiểm ngày, buổi, phân ca và thông tin bác sĩ dùng chung cho lưới giờ và đặt hộ. */
    private Context context(LocalDate date, Long workShiftId, Long doctorUserId) {
        WorkShiftResponse ws = checkDateAndShift(date, workShiftId);
        BookingDoctorInfo doctor = catalog.bookingDoctor(doctorUserId);
        if (!schedule.isAssigned(date, workShiftId, doctorUserId)) {
            throw ApiException.badRequest("NOT_ON_SHIFT", "Bác sĩ không trực buổi này");
        }
        return new Context(ws, doctor);
    }

    /** Ngày trong [hôm nay, hôm nay + 6] và buổi đang bật. */
    private WorkShiftResponse checkDateAndShift(LocalDate date, Long workShiftId) {
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today) || date.isAfter(today.plusDays(DAYS_AHEAD))) {
            throw ApiException.badRequest("DATE_OUT_OF_RANGE", "Chỉ đặt được trong 7 ngày tới");
        }
        return schedule.activeShift(workShiftId);
    }

    /** Giờ bắt đầu các slot: start + k*slot, slot phải kết thúc trong ca. */
    private static List<LocalTime> grid(ClinicShift shift) {
        List<LocalTime> times = new ArrayList<>();
        int slot = shift.slotMinutes();
        for (LocalTime t = shift.startTime();
             !t.plusMinutes(slot).isAfter(shift.endTime()) && times.size() < shift.maxPatients();
             t = t.plusMinutes(slot)) {
            times.add(t);
        }
        return times;
    }

    private Set<LocalTime> takenTimes(Long doctorStaffId, LocalDate date) {
        OffsetDateTime from = date.atStartOfDay(CLINIC_ZONE).toOffsetDateTime();
        OffsetDateTime to = date.plusDays(1).atStartOfDay(CLINIC_ZONE).toOffsetDateTime();
        Set<LocalTime> taken = new HashSet<>();
        for (OffsetDateTime at : appointments.findTakenStartAt(doctorStaffId, from, to)) {
            taken.add(at.atZoneSameInstant(CLINIC_ZONE).toLocalTime().truncatedTo(ChronoUnit.MINUTES));
        }
        return taken;
    }

    private String newBookingCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String code = sb.toString();
            if (!appointments.existsByBookingCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Không sinh được mã lịch duy nhất");
    }

    private Appointment saveFlushCatchingSlotTaken(Appointment a) {
        try {
            return appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_appointment_doctor_slot")) {
                throw new ApiException(HttpStatus.CONFLICT, "SLOT_TAKEN", "Giờ này vừa có người đặt, vui lòng chọn giờ khác");
            }
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_appointment_shift_queue")) {
                throw new ApiException(HttpStatus.CONFLICT, "QUEUE_CONFLICT", "Số thứ tự vừa thay đổi, vui lòng thử lại");
            }
            throw e;
        }
    }

    /** includeCurrent = true: chấp nhận cả ô giờ đang diễn ra (slot_start + slotMinutes > now) khi check-in / đổi bác sĩ. */
    private static boolean slotSelectableToday(LocalTime slotStart, int slotMinutes, LocalTime now, boolean includeCurrent) {
        return includeCurrent ? slotStart.plusMinutes(slotMinutes).isAfter(now) : slotStart.isAfter(now);
    }

    private AppointmentRow row(Long id) {
        return appointments.findRow(id).map(AppointmentService::toRow)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
    }

    private static AppointmentRow toRow(AppointmentRowView v) {
        return new AppointmentRow(v.getId(), v.getBookingCode(), LocalDate.parse(v.getVisitDate()), v.getWorkShiftId(),
                v.getWorkShiftName(), v.getWorkShiftStart(), v.getWorkShiftEnd(), clinicTime(v.getStartAt()),
                clinicTime(v.getEndAt()), v.getStatus(), v.getChannel(), Boolean.TRUE.equals(v.getDesignated()),
                v.getPatientId(), v.getPatientCode(), v.getPatientName(), v.getPhone(), v.getAllergyNote(),
                v.getDoctorUserId(), v.getDoctorName(), v.getSpecialtyId(), v.getSpecialtyName(), v.getRoomName(),
                v.getQueueNumber(), clinicTime(v.getCheckedInAt()), v.getCreatedByName(), v.getCancelReason(),
                clinicTime(v.getCreatedAt()));
    }

    /** Giờ phòng khám (+07:00) cho JSON, không phụ thuộc múi giờ của server. */
    private static OffsetDateTime clinicTime(Instant at) {
        return at == null ? null : at.atZone(CLINIC_ZONE).toOffsetDateTime();
    }

    private static boolean isStatus(String s) {
        for (Appointment.Status st : Appointment.Status.values()) {
            if (st.name().equals(s)) {
                return true;
            }
        }
        return false;
    }
}
