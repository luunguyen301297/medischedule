package vn.medischedule.booking.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.dto.AppointmentDtos.CancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.CheckInRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ConfirmAppointmentRequest;
import vn.medischedule.booking.dto.AppointmentDtos.DoctorQueueCard;
import vn.medischedule.booking.dto.AppointmentDtos.GuestBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.MyAppointment;
import vn.medischedule.booking.dto.AppointmentDtos.MyAppointments;
import vn.medischedule.booking.dto.AppointmentDtos.MyPerson;
import vn.medischedule.booking.dto.AppointmentDtos.NewPatient;
import vn.medischedule.booking.dto.AppointmentDtos.PastDoctor;
import vn.medischedule.booking.dto.AppointmentDtos.PatientCancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.PatientRescheduleRequest;
import vn.medischedule.booking.dto.AppointmentDtos.PatientBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.QueueItem;
import vn.medischedule.booking.dto.AppointmentDtos.ReassignRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ReorderQueueRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ShiftDoctorLoad;
import vn.medischedule.booking.dto.AppointmentDtos.Slot;
import vn.medischedule.booking.dto.AppointmentDtos.SlotGrid;
import vn.medischedule.booking.dto.AppointmentDtos.StaffBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.StaffRescheduleRequest;
import vn.medischedule.booking.dto.AppointmentDtos.WalkInRequest;
import vn.medischedule.booking.dto.AppointmentDtos.WebBookingResponse;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.AppointmentRowView;
import vn.medischedule.booking.repository.AppointmentRepository.DoctorShiftCountView;
import vn.medischedule.booking.repository.AppointmentRepository.MyAppointmentView;
import vn.medischedule.booking.repository.AppointmentRepository.QueueRowView;
import vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.schedule.dto.ScheduleDtos.ClinicShift;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.ShiftAppointmentStatsProvider;
import vn.medischedule.schedule.service.WorkScheduleService;
import vn.medischedule.commission.service.DoctorVisitIncomeProvider;
import vn.medischedule.system.service.SystemSettingService;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Lịch hẹn: nhân viên (ADMIN, RECEPTIONIST) xem danh sách, lưới giờ, đặt hộ, hủy; khách / bệnh nhân tự đặt trên trang
 * chủ (docs/design/web-booking-tech-design.md).
 * Ca khám (bảng shift) sinh lười từ phân ca làm việc khi có lịch đầu tiên. Thiết kế: docs/design/admin-booking-tech-design.md
 */
@Service
@Transactional
public class AppointmentService implements ShiftAppointmentStatsProvider, DoctorVisitIncomeProvider {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Đặt được hôm nay → hôm nay + 6, giống form đặt lịch của khách. */
    static final int DAYS_AHEAD = 6;
    static final int MAX_LIST_DAYS = 31;
    static final int MAX_PAGE_SIZE = 100;
    static final String MAX_PENDING_KEY = "booking.max_pending_per_phone";
    static final int MAX_PENDING_DEFAULT = 2;
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    static final String CANCEL_BEFORE_KEY = "booking.cancel_before_hours";
    static final int CANCEL_BEFORE_DEFAULT = 2;
    /** Tab Đã qua / Đã hủy của "Lịch hẹn của tôi" chỉ lấy lịch trong 24 tháng gần nhất (GĐ-13). */
    static final int MY_HISTORY_MONTHS = 24;
    /** Khóa người khám trong "Lịch hẹn của tôi" cho hồ sơ của chính tài khoản. */
    static final String SELF_KEY = "self";
    /** Số lần đổi lịch tối đa (CHECK reschedule_count BETWEEN 0 AND 2 trong DB). */
    static final int MAX_RESCHEDULES = 2;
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
    private final AuthService auth;
    private final PriceListService prices;
    private final NotificationService notifications;
    private final QueueEventHub hub;

    /** Đổi được trong test. */
    Clock clock = Clock.system(CLINIC_ZONE);

    @Autowired
    public AppointmentService(AppointmentRepository appointments, WorkScheduleService schedule,
                              ClinicCatalogService catalog, PatientService patients, SystemSettingService settings,
                              AuthService auth, PriceListService prices, NotificationService notifications,
                              QueueEventHub hub) {
        this.appointments = appointments;
        this.schedule = schedule;
        this.catalog = catalog;
        this.patients = patients;
        this.settings = settings;
        this.auth = auth;
        this.prices = prices;
        this.notifications = notifications;
        this.hub = hub;
    }

    public AppointmentService(AppointmentRepository appointments, WorkScheduleService schedule,
                              ClinicCatalogService catalog, PatientService patients, SystemSettingService settings,
                              AuthService auth, PriceListService prices, NotificationService notifications) {
        this(appointments, schedule, catalog, patients, settings, auth, prices, notifications, null);
    }

    public AppointmentService(AppointmentRepository appointments, WorkScheduleService schedule,
                              ClinicCatalogService catalog, PatientService patients, SystemSettingService settings,
                              AuthService auth, PriceListService prices) {
        this(appointments, schedule, catalog, patients, settings, auth, prices, null, null);
    }

    // ---------- Bác sĩ từng khám ----------

    /**
     * Bác sĩ đã khám xong cho hồ sơ chính của tài khoản, kèm ngày khám gần nhất; không đọc chẩn đoán hay hồ sơ người thân.
     * ponytail: chỉ gồm bác sĩ đang đặt lịch được (hoạt động, có khoa và phòng); cần cả người khác thì thêm hàm ở catalog.
     */
    @Transactional(readOnly = true)
    public List<PastDoctor> pastDoctorsOf(Long userId) {
        var mine = patients.ownedBy(userId);
        if (mine.isEmpty()) {
            return List.of();
        }
        List<Long> done = appointments.findDoneIdsByPatientIdOrderByVisitDateDescIdDesc(mine.get().id());
        if (done.isEmpty()) {
            return List.of();
        }
        Map<Long, LocalDate> lastByStaff = appointments.findAllById(done).stream()
                .filter(a -> a.getDoctorId() != null)
                .collect(Collectors.toMap(Appointment::getDoctorId, Appointment::getVisitDate,
                        (a, b) -> a.isAfter(b) ? a : b));
        return catalog.bookingDoctorsByUser().values().stream()
                .filter(d -> lastByStaff.containsKey(d.staffId()))
                .map(d -> new PastDoctor(d.userId(), d.fullName(), d.specialtyId(), d.specialtyName(),
                        lastByStaff.get(d.staffId())))
                .toList();
    }

    // ---------- Danh sách ----------

    @Transactional(readOnly = true)
    public Page<AppointmentRow> list(LocalDate from, LocalDate to, Long doctorUserId, String status, String q,
                                     int page, int size) {
        return list(from, to, null, doctorUserId, status, q, page, size);
    }

    @Transactional(readOnly = true)
    public Page<AppointmentRow> list(LocalDate from, LocalDate to, Long workShiftId, Long doctorUserId, String status,
                                     String q, int page, int size) {
        return list(from, to, workShiftId, doctorUserId, status, null, q, page, size);
    }

    @Transactional(readOnly = true)
    public Page<AppointmentRow> list(LocalDate from, LocalDate to, Long workShiftId, Long doctorUserId, String status,
                                     Boolean confirmed, String q, int page, int size) {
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
        String confirmFilter = confirmed == null ? "ALL" : (confirmed ? "CONFIRMED" : "UNCONFIRMED");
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
            rows = (confirmed == null
                    ? appointments.searchRows(start, end, doctor, st, term, like, prefix, code, pageSize, offset)
                    : appointments.searchRows(start, end, doctor, st, confirmFilter, term, like, prefix, code, pageSize, offset))
                    .stream().map(AppointmentService::toRow).toList();
            total = confirmed == null
                    ? appointments.countRows(start, end, doctor, st, term, like, prefix, code)
                    : appointments.countRows(start, end, doctor, st, confirmFilter, term, like, prefix, code);
        } else {
            rows = (confirmed == null
                    ? appointments.searchRowsByShift(start, end, workShiftId, doctor, st, term, like, prefix, code, pageSize, offset)
                    : appointments.searchRowsByShift(start, end, workShiftId, doctor, st, confirmFilter, term, like, prefix, code, pageSize, offset))
                    .stream().map(AppointmentService::toRow).toList();
            total = confirmed == null
                    ? appointments.countRowsByShift(start, end, workShiftId, doctor, st, term, like, prefix, code)
                    : appointments.countRowsByShift(start, end, workShiftId, doctor, st, confirmFilter, term, like, prefix, code);
        }
        return new PageImpl<>(rows, PageRequest.of(pageNo, pageSize), total);
    }

    /** Lịch sử các lượt khám của một hồ sơ bệnh nhân tại quầy lễ tân (mới nhất trước). */
    @Transactional(readOnly = true)
    public Page<AppointmentRow> listByPatient(Long patientId, int page, int size) {
        patients.requireActive(patientId);
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int pageNo = Math.max(page, 0);
        long offset = (long) pageNo * pageSize;
        List<AppointmentRow> rows = appointments.searchRowsByPatient(patientId, pageSize, offset)
                .stream().map(AppointmentService::toRow).toList();
        long total = appointments.countRowsByPatient(patientId);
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
        if (req.doctorUserId() != null && req.startTime() == null) {
            throw ApiException.badRequest("SLOT_REQUIRED", "Chọn giờ khám với bác sĩ đã chỉ định");
        }
        Supplier<PatientLite> patient = () -> {
            if (req.patientId() != null) {
                PatientLite p = patients.requireActive(req.patientId());
                if (!phone.equals(p.phone())) {
                    throw ApiException.badRequest("PATIENT_PHONE_MISMATCH", "Hồ sơ đã chọn không thuộc số điện thoại này");
                }
                return p;
            }
            return patients.findOrCreateAtReception(np.fullName(), phone, np.dateOfBirth(), np.gender());
        };
        return row(place(new Draft(req.date(), req.workShiftId(), req.specialtyId(), req.doctorUserId(), req.startTime(),
                phone, Appointment.Channel.STAFF, staffUserId, req.symptoms(), null), patient));
    }

    // ---------- Khách / bệnh nhân tự đặt trên trang chủ ----------

    /** Khách chưa đăng nhập: kênh GUEST, hồ sơ tìm/tạo theo họ tên + SĐT. Chọn bác sĩ mà không chọn giờ thì tự xếp giờ trống sớm nhất. */
    public WebBookingResponse createByGuest(GuestBookingRequest req) {
        String phone = req.phone().trim();
        Long id = place(new Draft(req.date(), req.workShiftId(), req.specialtyId(), req.doctorUserId(), req.startTime(), phone,
                Appointment.Channel.GUEST, null, req.symptoms(), null), () -> patients.findOrCreateGuest(req.fullName(), phone));
        return webRow(id);
    }

    /**
     * Bệnh nhân đã đăng nhập, kênh WEB. Cho mình: hồ sơ của tài khoản, họ tên/SĐT lấy từ tài khoản. Đặt hộ có SĐT: hồ
     * sơ riêng theo họ tên + SĐT người khám, không gắn tài khoản; giới hạn lịch chờ tính theo SĐT người khám. Đặt hộ
     * không SĐT: lịch chưa có hồ sơ, chỉ ghi họ tên, SĐT liên lạc = SĐT tài khoản (remove-patient-relatives AC-07). Lịch
     * ghi bookedByUserId để hiện trong "Lịch hẹn của tôi" của tài khoản.
     */
    public WebBookingResponse createByPatient(Long userId, PatientBookingRequest req) {
        String phone;
        Supplier<PatientLite> patient;
        String patientName = null;
        String otherPhone = req.other() == null || req.other().phone() == null ? "" : req.other().phone().trim();
        if (req.other() != null && !otherPhone.isEmpty()) {
            phone = otherPhone;
            patient = () -> patients.findOrCreateGuest(req.other().fullName(), phone);
        } else {
            UserResponse me = auth.get(userId);
            if (me.phone() == null || me.phone().isBlank()) {
                throw ApiException.badRequest("PHONE_REQUIRED", "Tài khoản chưa có số điện thoại, vui lòng cập nhật trước khi đặt");
            }
            phone = me.phone().trim();
            if (req.other() != null) {
                patient = () -> null;
                patientName = req.other().fullName().trim();
            } else {
                patient = () -> patients.findOrCreateSelf(userId, me.fullName(), phone);
            }
        }
        Appointment.Channel resolvedChannel = req.channel() == Appointment.Channel.APP
                || req.channel() == Appointment.Channel.AI
                ? req.channel()
                : Appointment.Channel.WEB;
        Long id = place(new Draft(req.date(), req.workShiftId(), req.specialtyId(), req.doctorUserId(), req.startTime(), phone,
                resolvedChannel, null, req.symptoms(), userId), patient, patientName);
        return webRow(id);
    }

    /**
     * Xếp ngày / buổi / bác sĩ / giờ vào một lịch — dùng chung cho đặt mới ({@link #place}) và đổi lịch
     * ({@link #rescheduleByPatient}). Kiểm khoảng ngày, buổi mở, buổi hôm nay đã kết thúc, chuyên khoa hoạt động; có bác sĩ
     * thì khóa/tạo ca khám rồi kiểm giờ startTime hoặc tự xếp giờ trống sớm nhất (startTime null). Không chọn bác sĩ: xóa
     * ca khám, bác sĩ, giờ, bỏ đánh dấu chỉ định. Chỉ ghi vào đối tượng, người gọi tự lưu.
     */
    private void assignSchedule(Appointment a, LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId,
                                LocalTime startTime) {
        if (doctorUserId != null) {
            Context c = context(date, workShiftId, doctorUserId);
            ClinicShift shift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), date, c.workShift,
                    c.doctor.roomId(), c.doctor.slotMinutes());
            boolean today = date.equals(LocalDate.now(clock));
            LocalTime now = LocalTime.now(clock);
            boolean sameShift = shift.id().equals(a.getShiftId());
            boolean full = !sameShift && appointments.countByShiftIdAndStatusNot(shift.id(), Appointment.Status.CANCELLED)
                    >= shift.maxPatients();
            LocalTime time;
            if (startTime != null) {
                time = startTime.truncatedTo(ChronoUnit.MINUTES);
                if (!grid(shift).contains(time) || (today && !time.isAfter(now))) {
                    throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ, vui lòng chọn lại");
                }
                if (full) {
                    throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Buổi khám này đã kín lịch");
                }
            } else {
                // Ca khám đang bị khóa nên request khác cùng bác sĩ/buổi chờ tới khi lịch này lưu xong (AC-15)
                Set<LocalTime> taken = full ? Set.of() : takenTimes(c.doctor.staffId(), date);
                time = full ? null : grid(shift).stream()
                        .filter(t -> !taken.contains(t) && !(today && !t.isAfter(now)))
                        .findFirst().orElse(null);
                if (time == null) {
                    throw new ApiException(HttpStatus.CONFLICT, "DOCTOR_FULL",
                            "Bác sĩ đã kín lịch buổi này, vui lòng chọn buổi khác hoặc để phòng khám sắp xếp");
                }
            }
            a.setShiftId(shift.id());
            a.setDoctorId(c.doctor.staffId());
            a.setSpecialtyId(c.doctor.specialtyId());
            a.setStartAt(date.atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime());
            a.setDesignated(true);
            // Phí chốt theo khoa của bác sĩ, không theo khoa lọc trong form (price-list AC-11, AC-12, AC-16)
            a.setDesignationFee(prices.designationFee(c.doctor.specialtyId()));
        } else {
            // Không chọn bác sĩ: lịch chưa xếp (đổi lịch từ lịch có bác sĩ thì bỏ ca khám, bác sĩ, giờ cũ)
            WorkShiftResponse ws = checkDateAndShift(date, workShiftId);
            if (date.equals(LocalDate.now(clock)) && !ws.endTime().isAfter(LocalTime.now(clock))) {
                throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
            }
            if (specialtyId != null && catalog.activeSpecialtyOptions().stream()
                    .noneMatch(o -> o.id().equals(specialtyId))) {
                throw ApiException.badRequest("SPECIALTY_INVALID", "Chuyên khoa không còn hoạt động");
            }
            a.setShiftId(null);
            a.setDoctorId(null);
            a.setStartAt(null);
            a.setDesignated(false);
            a.setSpecialtyId(specialtyId);
            a.setDesignationFee(BigDecimal.ZERO);
        }
        a.setVisitDate(date);
        a.setWorkShiftId(workShiftId);
    }

    /**
     * Lưu một lịch hẹn. Có bác sĩ = lịch chỉ định: startTime có thì kiểm giờ đó, null thì tự xếp giờ trống sớm nhất.
     * Thứ tự khóa: ca khám → SĐT → tìm/tạo hồ sơ (dưới khóa SĐT để không tạo hai hồ sơ) → lưu.
     */
    private Long place(Draft d, Supplier<PatientLite> patientOf) {
        return place(d, patientOf, null);
    }

    /** patientOf trả null = lịch chưa có hồ sơ, khi đó patientName (họ tên người khám) bắt buộc. */
    private Long place(Draft d, Supplier<PatientLite> patientOf, String patientName) {
        Appointment a = new Appointment();
        assignSchedule(a, d.date(), d.workShiftId(), d.specialtyId(), d.doctorUserId(), d.startTime());

        String phone = d.phone();
        appointments.lockPhone(phone);
        checkPendingLimit(phone, d.date(), d.channel());

        // Đã giữ khóa theo SĐT (lockPhone) nên hai request cùng khách không tạo hai hồ sơ
        PatientLite patient = patientOf.get();

        a.setBookingCode(newBookingCode());
        a.setPatientId(patient == null ? null : patient.id());
        a.setPatientName(patient == null ? patientName : null);
        a.setBookerPhone(phone);
        a.setChannel(d.channel());
        a.setCreatedByUserId(d.createdByUserId());
        a.setBookedByUserId(d.bookedByUserId());
        a.setSymptoms(d.symptoms() == null || d.symptoms().isBlank() ? null : d.symptoms().trim());
        a = saveFlushCatchingSlotTaken(a);
        if (d.channel() == Appointment.Channel.GUEST
                || d.channel() == Appointment.Channel.WEB
                || d.channel() == Appointment.Channel.APP
                || d.channel() == Appointment.Channel.AI) {
            AppointmentRow created = row(a.getId());
            String patientLabel = created.patientName() != null ? created.patientName() : d.phone();
            String shiftLabel = created.workShiftName() != null ? created.workShiftName() : "";
            notifyReceptionistsSafe(Notification.Type.APPOINTMENT_CREATED, a.getId(),
                    "Lịch hẹn mới mã %s từ %s (%s ngày %s)."
                            .formatted(created.bookingCode(), patientLabel, shiftLabel, created.visitDate().format(DAY_FORMAT)),
                    "/admin/bookings", d.bookedByUserId());
        }
        return a.getId();
    }

    /**
     * Tạo lịch hẹn chỉ định bác sĩ từ yêu cầu đặt bác sĩ (AC-22): khi chọn tạo hồ sơ mới (patientId == null) thì tạo
     * hồ sơ độc lập, không tự gộp hay ghi đè hồ sơ cũ cùng SĐT.
     */
    public AppointmentRow createFromDoctorRequest(Long staffUserId, StaffBookingRequest req) {
        return createFromDoctorRequest(staffUserId, req, null);
    }

    public AppointmentRow createFromDoctorRequest(Long staffUserId, StaffBookingRequest req, Long bookedByUserId) {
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
        checkPendingLimit(phone, req.date(), Appointment.Channel.STAFF);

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
        a.setDesignationFee(prices.designationFee(c.doctor.specialtyId()));
        a.setChannel(Appointment.Channel.STAFF);
        a.setCreatedByUserId(staffUserId);
        a.setBookedByUserId(bookedByUserId);
        a.setConfirmedAt(OffsetDateTime.now(clock));
        a.setConfirmedByUserId(staffUserId);
        a.setSymptoms(req.symptoms() == null || req.symptoms().isBlank() ? null : req.symptoms().trim());
        a = saveFlushCatchingSlotTaken(a);
        publishQueueAfterCommit(a.getId());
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
        short nextQueue;
        if (a.getDoctorId() == null) {
            if (req == null || req.doctorUserId() == null) {
                throw ApiException.badRequest("DOCTOR_REQUIRED", "Chọn bác sĩ trực để xếp cho lịch chưa chỉ định");
            }
            Context c = context(today, a.getWorkShiftId(), req.doctorUserId());
            ClinicShift shift = schedule.lockOrCreateClinicShift(c.doctor.staffId(), today, c.workShift,
                    c.doctor.roomId(), c.doctor.slotMinutes());
            shiftId = shift.id();
            nextQueue = (short) (appointments.maxQueueNumber(shiftId) + 1);

            OffsetDateTime startAt;
            if (req.startTime() != null) {
                LocalTime time = req.startTime().truncatedTo(ChronoUnit.MINUTES);
                if (!grid(shift).contains(time) || !slotSelectableToday(time, shift.slotMinutes(), nowTime, true)) {
                    throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ hoặc đã qua, vui lòng chọn lại");
                }
                if (appointments.countScheduledInShift(shift.id()) >= shift.maxPatients()) {
                    throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Buổi khám của bác sĩ đã kín lịch hẹn");
                }
                startAt = today.atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime();
            } else {
                // Cấp STT trực tiếp vào hàng đợi ca, đẩy khung giờ dự kiến theo tải đang chờ/đang khám
                startAt = nextQueueStartAt(shift, today, OffsetDateTime.now(clock));
            }

            a.setShiftId(shiftId);
            a.setDoctorId(c.doctor.staffId());
            a.setSpecialtyId(c.doctor.specialtyId());
            a.setStartAt(startAt);
            a.setDesignated(false);
        } else {
            shiftId = schedule.lockClinicShift(a.getShiftId()).id();
            nextQueue = (short) (appointments.maxQueueNumber(shiftId) + 1);
        }

        if (a.getPatientId() == null) {
            // Lịch đặt hộ không SĐT: lễ tân nhập hồ sơ như khách vãng lai, dùng lại hồ sơ cùng SĐT + họ tên nếu có
            if (req == null || req.patient() == null) {
                throw ApiException.badRequest("PATIENT_REQUIRED", "Chọn hồ sơ bệnh nhân hoặc nhập thông tin tạo hồ sơ mới");
            }
            a.setPatientId(patients.findOrCreateFromReception(req.patient()).id());
            a.setPatientName(null);
        } else if (req != null && req.patient() != null) {
            patients.updateAtReception(a.getPatientId(), req.patient());
        }

        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setCheckedInAt(OffsetDateTime.now(clock));
        if (a.getConfirmedAt() == null) {
            a.setConfirmedAt(a.getCheckedInAt());
        }
        a.setQueueNumber(nextQueue);
        saveFlushCatchingSlotTaken(a);
        publishQueueAfterCommit(id);
        AppointmentRow saved = row(id);
        notifyDoctorSafe(saved.doctorUserId(), Notification.Type.PATIENT_CHECKED_IN, saved.id(),
                "BN %s đã check-in · STT #%s (mã %s)."
                        .formatted(saved.patientName(), nextQueue, saved.bookingCode()),
                "/doctor", null);
        notifyAppointmentRecipients(a, saved, Notification.Type.PATIENT_CHECKED_IN, () -> {
            String doctorPart = saved.doctorName() != null ? " · BS " + saved.doctorName() : "";
            String roomPart = saved.roomName() != null ? " (Phòng " + saved.roomName() + ")" : "";
            return "Lịch %s đã được check-in · STT #%s%s%s."
                    .formatted(saved.bookingCode(), nextQueue, doctorPart, roomPart);
        }, null);
        return saved;
    }

    /**
     * Lễ tân xác nhận lịch hẹn đặt trước sau khi rà lịch / gọi điện cho người đặt (15-20 phút sau khi đặt).
     * Chuyển từ Chờ xác nhận -> Đã xác nhận và bắn thông báo IN_APP về tài khoản bệnh nhân.
     */
    public AppointmentRow confirm(Long id, Long staffUserId, ConfirmAppointmentRequest req) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CONFIRM_ELIGIBLE",
                    "Chỉ xác nhận được lịch hẹn đang ở trạng thái Đã đặt");
        }
        if (a.getConfirmedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_CONFIRMED",
                    "Lịch hẹn này đã được xác nhận trước đó");
        }
        String note = req == null || req.note() == null ? null : req.note().trim();
        if (note != null && note.isEmpty()) {
            note = null;
        }
        a.setConfirmedAt(OffsetDateTime.now(clock));
        a.setConfirmedByUserId(staffUserId);
        a.setConfirmNote(note);
        appointments.save(a);
        AppointmentRow saved = row(id);
        notifyAppointmentRecipients(a, saved, Notification.Type.APPOINTMENT_CONFIRMED, () -> {
            String dateStr = saved.visitDate().format(DAY_FORMAT);
            String shiftPart = saved.workShiftName() != null ? " (" + saved.workShiftName() + ")" : "";
            String doctorPart = saved.doctorName() != null ? " · BS " + saved.doctorName() : "";
            return "Lịch %s ngày %s%s%s đã được phòng khám xác nhận."
                    .formatted(saved.bookingCode(), dateStr, shiftPart, doctorPart);
        }, staffUserId);
        return saved;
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
        OffsetDateTime estimatedStartAt = nextQueueStartAt(shift, today, now);

        Appointment a = new Appointment();
        a.setBookingCode(newBookingCode());
        a.setPatientId(patient.id());
        a.setBookerPhone(phone);
        a.setVisitDate(today);
        a.setWorkShiftId(req.workShiftId());
        a.setSpecialtyId(c.doctor.specialtyId());
        a.setShiftId(shift.id());
        a.setDoctorId(c.doctor.staffId());
        a.setStartAt(estimatedStartAt);
        a.setDesignated(false);
        a.setChannel(Appointment.Channel.WALK_IN);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setQueueNumber(nextQueue);
        a.setCheckedInAt(now);
        a.setConfirmedAt(now);
        a.setConfirmedByUserId(staffUserId);
        a.setCreatedByUserId(staffUserId);
        a.setSymptoms(req.symptoms() == null || req.symptoms().isBlank() ? null : req.symptoms().trim());
        a = saveFlushCatchingSlotTaken(a);
        publishQueueAfterCommit(a.getId());
        AppointmentRow saved = row(a.getId());
        notifyDoctorSafe(saved.doctorUserId(), Notification.Type.PATIENT_CHECKED_IN, saved.id(),
                "Khách vãng lai %s vừa tiếp nhận · STT #%s (mã %s)."
                        .formatted(saved.patientName(), nextQueue, saved.bookingCode()),
                "/doctor", staffUserId);
        return saved;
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
        return cancel(id, req, null);
    }

    public AppointmentRow cancel(Long id, CancelRequest req, Long staffUserId) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED && a.getStatus() != Appointment.Status.CHECKED_IN) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CANCELLABLE",
                    "Chỉ hủy được lịch đang ở trạng thái Đã đặt hoặc Đã check-in");
        }
        boolean wasCheckedIn = a.getStatus() == Appointment.Status.CHECKED_IN;
        String reason = req.reason().trim();
        a.setStatus(Appointment.Status.CANCELLED);
        a.setCancelReason(reason);
        a.setCancelledAt(OffsetDateTime.now(clock));
        appointments.flush();
        if (wasCheckedIn) {
            publishQueueAfterCommit(id);
        }
        AppointmentRow saved = row(id);
        notifyAppointmentRecipients(a, saved, Notification.Type.APPOINTMENT_CANCELLED,
                () -> "Lịch hẹn mã %s ngày %s đã được phòng khám hủy. Lý do: %s."
                        .formatted(saved.bookingCode(), saved.visitDate().format(DAY_FORMAT), reason),
                staffUserId);
        if (wasCheckedIn) {
            notifyDoctorSafe(saved.doctorUserId(), Notification.Type.APPOINTMENT_CANCELLED, saved.id(),
                    "BN %s (mã %s) đã hủy lịch sau check-in. Lý do: %s."
                            .formatted(saved.patientName(), saved.bookingCode(), reason),
                    "/doctor", staffUserId);
        }
        return saved;
    }

    /**
     * Lễ tân đổi lịch hẹn hộ khách (trạng thái BOOKED): không bị giới hạn mốc 2 giờ và không bị chặn bởi trần 2 lần
     * đổi của bệnh nhân. Nếu rescheduleCount &lt; 2 thì tăng +1, đạt 2 thì giữ nguyên 2 (khớp DB CHECK 0..2).
     */
    public AppointmentRow rescheduleByStaff(Long id, StaffRescheduleRequest req) {
        return rescheduleByStaff(id, req, null);
    }

    public AppointmentRow rescheduleByStaff(Long id, StaffRescheduleRequest req, Long staffUserId) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_RESCHEDULABLE",
                    "Chỉ đổi được lịch hẹn đang ở trạng thái Đã đặt");
        }
        if (req.doctorUserId() != null && req.startTime() == null) {
            throw ApiException.badRequest("SLOT_REQUIRED", "Chọn giờ khám với bác sĩ đã chỉ định");
        }
        if (sameScheduleForStaff(a, req)) {
            throw ApiException.badRequest("SAME_SCHEDULE", "Lịch mới trùng lịch hiện tại");
        }

        assignSchedule(a, req.date(), req.workShiftId(), req.specialtyId(), req.doctorUserId(), req.startTime());
        try {
            appointments.lockPhone(a.getBookerPhone());
            checkPendingLimit(a.getBookerPhone(), req.date(), Appointment.Channel.STAFF, a.getId());
            if (a.getRescheduleCount() < MAX_RESCHEDULES) {
                a.setRescheduleCount((short) (a.getRescheduleCount() + 1));
            }
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            throw translateConflict(e);
        }
        AppointmentRow saved = row(id);
        notifyAppointmentRecipients(a, saved, Notification.Type.APPOINTMENT_RESCHEDULED, () -> {
            String when = saved.startAt() != null
                    ? "%s ngày %s".formatted(saved.startAt().format(TIME_FORMAT), saved.visitDate().format(DAY_FORMAT))
                    : "%s ngày %s".formatted(saved.workShiftName() != null ? saved.workShiftName() : "Buổi khám",
                            saved.visitDate().format(DAY_FORMAT));
            String doctorNote = saved.doctorName() != null ? " với " + saved.doctorName() : " (chờ xếp bác sĩ)";
            return "Lịch hẹn mã %s đã được phòng khám đổi sang %s%s.".formatted(saved.bookingCode(), when, doctorNote);
        }, staffUserId);
        return saved;
    }

    private boolean sameScheduleForStaff(Appointment a, StaffRescheduleRequest req) {
        if (!req.date().equals(a.getVisitDate()) || !req.workShiftId().equals(a.getWorkShiftId())) {
            return false;
        }
        if (req.doctorUserId() != null) {
            if (a.getDoctorId() == null || a.getStartAt() == null) {
                return false;
            }
            try {
                if (!a.getDoctorId().equals(catalog.bookingDoctor(req.doctorUserId()).staffId())) {
                    return false;
                }
            } catch (ApiException e) {
                return false;
            }
            LocalTime currentSlot = a.getStartAt().atZoneSameInstant(CLINIC_ZONE).toLocalTime()
                    .truncatedTo(ChronoUnit.MINUTES);
            return currentSlot.equals(req.startTime().truncatedTo(ChronoUnit.MINUTES));
        }
        return a.getDoctorId() == null && Objects.equals(a.getSpecialtyId(), req.specialtyId());
    }

    // ---------- Khu bệnh nhân: Lịch hẹn của tôi ----------

    /**
     * Lịch của mọi hồ sơ thuộc tài khoản + lịch tài khoản đã đặt trên web cho người khác (AC-04). Sắp tới lấy hết,
     * đã qua / đã hủy lấy 24 tháng. Web lọc theo người khám và chia tab.
     */
    @Transactional(readOnly = true)
    public MyAppointments myAppointments(Long userId) {
        int hours = cancelBeforeHours();
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<MyAppointment> items = appointments.findMyRows(userId, LocalDate.now(clock).minusMonths(MY_HISTORY_MONTHS))
                .stream().map(v -> toMine(v, hours, now)).toList();

        // Bộ lọc người khám: "Bản thân" trước, rồi từng người đã đặt hộ (có hồ sơ theo id, chưa có hồ sơ theo họ tên)
        Map<String, MyPerson> people = new LinkedHashMap<>();
        patients.ownedBy(userId).ifPresent(p -> people.put(SELF_KEY, new MyPerson(SELF_KEY, p.fullName(), true)));
        for (MyAppointment a : items) {
            people.putIfAbsent(a.personKey(), new MyPerson(a.personKey(), a.patientName(), a.forSelf()));
        }
        return new MyAppointments(hours, List.copyOf(people.values()), items);
    }

    /**
     * Bệnh nhân tự hủy. Thứ tự kiểm bắt buộc (TL Action Item 4): khóa dòng → phạm vi (404, không lộ lịch của tài khoản
     * khác) → trạng thái (409 NOT_CANCELLABLE) → hạn giờ (409 CANCEL_TOO_LATE). Lễ tân dùng {@link #cancel}.
     */
    public MyAppointment cancelByPatient(Long userId, Long id, PatientCancelRequest req) {
        Appointment a = appointments.lockById(id).orElseThrow(AppointmentService::myNotFound);
        if (!userId.equals(a.getBookedByUserId()) && !patients.isOwnedBy(a.getPatientId(), userId)) {
            throw myNotFound();
        }
        if (a.getStatus() != Appointment.Status.BOOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CANCELLABLE", "Lịch đã thay đổi trạng thái, vui lòng tải lại");
        }
        int hours = cancelBeforeHours();
        // Lịch cũ chưa xếp giờ có thể thiếu cả buổi (V20 chỉ bù work_shift_id khi có shift_id): không tính được hạn
        LocalTime shiftStart = a.getStartAt() == null && a.getWorkShiftId() != null
                ? schedule.shiftInfo(a.getWorkShiftId()).startTime() : null;
        OffsetDateTime deadline = cancelDeadline(a.getVisitDate(), a.getStartAt(), shiftStart, hours);
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (deadline == null || now.isAfter(deadline)) {
            throw new ApiException(HttpStatus.CONFLICT, "CANCEL_TOO_LATE", tooLateMessage(hours));
        }
        a.setStatus(Appointment.Status.CANCELLED);
        a.setCancelReason(req.reason().trim());
        a.setCancelledAt(now);
        appointments.flush();
        AppointmentRow cancelled = row(id);
        String patientLabel = cancelled.patientName() != null ? cancelled.patientName() : a.getBookerPhone();
        notifyReceptionistsSafe(Notification.Type.APPOINTMENT_CANCELLED, id,
                "BN %s đã tự hủy lịch mã %s ngày %s."
                        .formatted(patientLabel, cancelled.bookingCode(), cancelled.visitDate().format(DAY_FORMAT)),
                "/admin/bookings", userId);
        return appointments.findMyRow(userId, id).map(v -> toMine(v, hours, now)).orElseThrow(AppointmentService::myNotFound);
    }

    /**
     * Bệnh nhân đổi lịch: giữ mã lịch, người khám, triệu chứng, kênh; xếp lại ngày / buổi / bác sĩ bằng cùng hàm của đặt
     * mới ({@link #assignSchedule}). Thứ tự kiểm bắt buộc (TL Action Item 3): khóa dòng → phạm vi (404) → trạng thái (409
     * NOT_RESCHEDULABLE) → số lần đổi (409 RESCHEDULE_LIMIT) → hạn giờ của lịch HIỆN TẠI (409 RESCHEDULE_TOO_LATE) → trùng
     * lịch hiện tại (400 SAME_SCHEDULE) → xếp lịch mới → khóa SĐT + giới hạn theo ngày mới không tính chính lịch này →
     * tăng số lần đổi → lưu. Thứ tự khóa: dòng lịch → ca khám → SĐT. Mọi lỗi ném exception nên transaction rollback, lần
     * đổi lỗi không tính (GĐ-06).
     */
    public MyAppointment rescheduleByPatient(Long userId, Long id, PatientRescheduleRequest req) {
        Appointment a = appointments.lockById(id).orElseThrow(AppointmentService::myNotFound);
        if (!userId.equals(a.getBookedByUserId()) && !patients.isOwnedBy(a.getPatientId(), userId)) {
            throw myNotFound();
        }
        if (a.getStatus() != Appointment.Status.BOOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_RESCHEDULABLE", "Lịch đã thay đổi trạng thái, vui lòng tải lại");
        }
        if (a.getRescheduleCount() >= MAX_RESCHEDULES) {
            throw new ApiException(HttpStatus.CONFLICT, "RESCHEDULE_LIMIT",
                    "Đã đổi lịch %d lần, không đổi thêm được. Muốn đổi, vui lòng hủy và đặt lịch mới."
                            .formatted(MAX_RESCHEDULES));
        }
        int hours = cancelBeforeHours();
        LocalTime shiftStart = a.getStartAt() == null && a.getWorkShiftId() != null
                ? schedule.shiftInfo(a.getWorkShiftId()).startTime() : null;
        OffsetDateTime deadline = cancelDeadline(a.getVisitDate(), a.getStartAt(), shiftStart, hours);
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (deadline == null || now.isAfter(deadline)) {
            throw new ApiException(HttpStatus.CONFLICT, "RESCHEDULE_TOO_LATE",
                    "Chỉ đổi được trước giờ hẹn %d giờ. Vui lòng gọi phòng khám.".formatted(hours));
        }
        if (sameSchedule(a, req)) {
            throw ApiException.badRequest("SAME_SCHEDULE", "Lịch mới trùng lịch hiện tại");
        }

        assignSchedule(a, req.date(), req.workShiftId(), req.specialtyId(), req.doctorUserId(), null);
        try {
            // a đã đổi trong persistence context: các query dưới tự flush trước, nên bắt lỗi trùng giờ cả ở đây
            appointments.lockPhone(a.getBookerPhone());
            checkPendingLimit(a.getBookerPhone(), req.date(), a.getChannel(), a.getId());
            a.setRescheduleCount((short) (a.getRescheduleCount() + 1));
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            throw translateConflict(e);
        }
        return appointments.findMyRow(userId, id).map(v -> toMine(v, hours, now)).orElseThrow(AppointmentService::myNotFound);
    }

    /**
     * Lịch mới giống lịch hiện tại (AC-09): cùng ngày, buổi và — có chọn bác sĩ — cùng bác sĩ; không chọn bác sĩ thì lịch
     * hiện tại cũng chưa xếp bác sĩ và cùng chuyên khoa. Lịch đang có bác sĩ đổi sang không chọn bác sĩ là khác.
     */
    private boolean sameSchedule(Appointment a, PatientRescheduleRequest req) {
        if (!req.date().equals(a.getVisitDate()) || !req.workShiftId().equals(a.getWorkShiftId())) {
            return false;
        }
        if (req.doctorUserId() != null) {
            if (a.getDoctorId() == null) {
                return false;
            }
            try {
                return a.getDoctorId().equals(catalog.bookingDoctor(req.doctorUserId()).staffId());
            } catch (ApiException e) {
                return false; // bác sĩ không hợp lệ: để assignSchedule báo lỗi như đặt mới
            }
        }
        return a.getDoctorId() == null && Objects.equals(a.getSpecialtyId(), req.specialtyId());
    }

    /** Dòng lịch hẹn cho hồ sơ khám (module emr kiểm quyền sở hữu sau đó). */
    @Transactional(readOnly = true)
    public Optional<AppointmentRow> rowForRecord(Long appointmentId) {
        return appointments.findRow(appointmentId).map(AppointmentService::toRow);
    }

    /** staff.id bác sĩ phụ trách lượt khám (module aftercare ghi vào đánh giá); rỗng nếu chưa xếp bác sĩ. */
    @Transactional(readOnly = true)
    public Optional<Long> doctorStaffId(Long appointmentId) {
        return appointments.findById(appointmentId).map(Appointment::getDoctorId);
    }

    /** Mã lịch Đã đặt của hồ sơ vào đúng ngày (AC-34), rỗng nếu chưa có. */
    @Transactional(readOnly = true)
    public Optional<String> bookedCodeOn(Long patientId, LocalDate date) {
        return appointments.findFirstByPatientIdAndVisitDateAndStatusOrderByIdAsc(patientId, date,
                Appointment.Status.BOOKED).map(Appointment::getBookingCode);
    }

    /**
     * Hạn tự hủy — hàm duy nhất cho cả danh sách và API hủy (TL Action Item 3): mốc − hours. Mốc = giờ hẹn nếu đã xếp,
     * ngược lại giờ bắt đầu buổi của ngày khám theo giờ phòng khám (GĐ-04). Thiếu cả hai thì null (không hủy được).
     */
    static OffsetDateTime cancelDeadline(LocalDate visitDate, OffsetDateTime startAt, LocalTime shiftStart, int hours) {
        OffsetDateTime anchor;
        if (startAt != null) {
            anchor = startAt.atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime();
        } else if (visitDate != null && shiftStart != null) {
            anchor = visitDate.atTime(shiftStart).atZone(CLINIC_ZONE).toOffsetDateTime();
        } else {
            return null;
        }
        return anchor.minusHours(hours);
    }

    static String tooLateMessage(int hours) {
        return "Chỉ hủy được trước giờ hẹn %d giờ. Vui lòng gọi phòng khám.".formatted(hours);
    }

    private int cancelBeforeHours() {
        return settings.intValue(CANCEL_BEFORE_KEY, CANCEL_BEFORE_DEFAULT);
    }

    private static ApiException myNotFound() {
        return ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại");
    }

    /** "self" cho hồ sơ của tài khoản, "p:{id}" người đặt hộ có hồ sơ, "n:{tên chuẩn hoá}" người đặt hộ chưa có hồ sơ. */
    static String personKey(boolean owned, Long patientId, String patientName) {
        if (owned) {
            return SELF_KEY;
        }
        if (patientId != null) {
            return "p:" + patientId;
        }
        String name = patientName == null ? "" : patientName.trim().replaceAll("\\s+", " ")
                .toLowerCase(java.util.Locale.forLanguageTag("vi"));
        return "n:" + name;
    }

    private static MyAppointment toMine(MyAppointmentView v, int hours, OffsetDateTime now) {
        boolean owned = Boolean.TRUE.equals(v.getOwned());
        short count = v.getRescheduleCount() == null ? 0 : v.getRescheduleCount();
        String status = v.getStatus();
        LocalDate visitDate = LocalDate.parse(v.getVisitDate());
        OffsetDateTime startAt = clinicTime(v.getStartAt());
        OffsetDateTime deadline = null;
        boolean cancellable = false;
        if (Appointment.Status.BOOKED.name().equals(status)) {
            LocalTime shiftStart = v.getWorkShiftStart() == null ? null : LocalTime.parse(v.getWorkShiftStart());
            deadline = cancelDeadline(visitDate, startAt, shiftStart, hours);
            cancellable = deadline != null && !now.isAfter(deadline);
        }
        return new MyAppointment(v.getId(), v.getBookingCode(), visitDate, v.getWorkShiftName(),
                v.getWorkShiftStart(), v.getWorkShiftEnd(), startAt, status, v.getChannel(),
                Boolean.TRUE.equals(v.getDesignated()), v.getDesignationFee(), v.getDoctorName(), v.getSpecialtyName(),
                v.getRoomName(), v.getQueueNumber(), clinicTime(v.getCheckedInAt()), v.getSymptoms(),
                v.getCancelReason(), clinicTime(v.getCancelledAt()), clinicTime(v.getCreatedAt()), v.getPatientId(),
                v.getPatientName(), owned, personKey(owned, v.getPatientId(), v.getPatientName()),
                owned && Boolean.TRUE.equals(v.getHasRecord()), cancellable, deadline,
                v.getWorkShiftId(), v.getSpecialtyId(), v.getDoctorUserId(), count, cancellable && count < MAX_RESCHEDULES,
                clinicTime(v.getConfirmedAt()), v.getConfirmNote());
    }

    /** Đổi bác sĩ cùng buổi hôm nay cho bệnh nhân đang CHECKED_IN; cấp STT mới ở cuối hàng đợi bác sĩ đích (AC-19, AC-20). */
    public AppointmentRow reassignDoctor(Long id, ReassignRequest req) {
        return reassignDoctor(id, req, null);
    }

    public AppointmentRow reassignDoctor(Long id, ReassignRequest req, Long staffUserId) {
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
        // Phòng khám đổi bác sĩ thì không thu phụ phí chỉ định (price-list AC-13)
        a.setDesignationFee(BigDecimal.ZERO);
        saveFlushCatchingSlotTaken(a);
        AppointmentRow saved = row(id);
        notifyAppointmentRecipients(a, saved, Notification.Type.APPOINTMENT_REASSIGNED, () -> {
            String roomPart = saved.roomName() != null ? " (Phòng %s)".formatted(saved.roomName()) : "";
            return "Lượt khám mã %s đã được chuyển sang %s%s · STT #%s."
                    .formatted(saved.bookingCode(), saved.doctorName(), roomPart, nextQueue);
        }, staffUserId);
        notifyDoctorSafe(saved.doctorUserId(), Notification.Type.APPOINTMENT_REASSIGNED, saved.id(),
                "BN %s (mã %s) vừa được điều phối sang ca của bạn · STT #%s."
                        .formatted(saved.patientName(), saved.bookingCode(), nextQueue),
                "/doctor", staffUserId);
        publishQueueAfterCommit(id);
        return saved;
    }

    /** Gửi thông báo in-app cho bệnh nhân khi Bác sĩ chuyển phòng khám (D3 transferDoctor). */
    void notifyDoctorTransferred(Appointment a, Long doctorUserId) {
        if (notifications == null) {
            return;
        }
        AppointmentRow saved = row(a.getId());
        notifyAppointmentRecipients(a, saved, Notification.Type.APPOINTMENT_REASSIGNED, () -> {
            String roomPart = saved.roomName() != null ? " (Phòng %s)".formatted(saved.roomName()) : "";
            return "Lượt khám mã %s đã được chuyển sang %s%s · STT #%s."
                    .formatted(saved.bookingCode(), saved.doctorName(), roomPart, saved.queueNumber());
        }, doctorUserId);
    }

    /**
     * Điều phối / đổi STT thủ công trong hàng đợi ca khám (chỉ áp dụng với lượt đang chờ CHECKED_IN; khóa cứng
     * IN_PROGRESS và DONE). Áp dụng cơ chế Chèn & Dịch chuyển (Insert/Shift) trên tập STT hiện hữu của nhóm đang chờ,
     * đồng thời gửi thông báo in-app cho từng bệnh nhân có STT thay đổi, 1 thông báo tổng hợp cho bác sĩ phụ trách ca
     * và phát SSE cập nhật màn hình gọi số công khai.
     */
    public AppointmentRow reorderQueue(Long id, ReorderQueueRequest req, Long staffUserId) {
        if (req == null || req.action() == null) {
            throw ApiException.badRequest("REORDER_ACTION_REQUIRED", "Chọn thao tác điều phối STT");
        }
        Appointment target = appointments.findById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (target.getStatus() != Appointment.Status.CHECKED_IN) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_REORDER_QUEUE",
                    "Chỉ đổi STT được cho bệnh nhân đang chờ khám (CHECKED_IN); không thể tác động lượt đang khám hoặc đã khám");
        }
        if (target.getShiftId() == null || target.getQueueNumber() == null) {
            throw ApiException.badRequest("QUEUE_NOT_ASSIGNED", "Lượt khám chưa được cấp số thứ tự trong ca");
        }

        schedule.lockClinicShift(target.getShiftId());

        List<Appointment> waiting = appointments.findCheckedInByShiftOrderByQueue(target.getShiftId());
        int fromIdx = -1;
        for (int i = 0; i < waiting.size(); i++) {
            if (waiting.get(i).getId().equals(id)) {
                fromIdx = i;
                break;
            }
        }
        if (fromIdx < 0) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_REORDER_QUEUE",
                    "Trạng thái lượt khám vừa thay đổi, vui lòng tải lại hàng đợi");
        }
        if (waiting.size() < 2) {
            throw ApiException.badRequest("QUEUE_CANNOT_REORDER",
                    "Ca khám hiện chỉ có 1 bệnh nhân đang chờ, không thể thay đổi thứ tự");
        }

        short[] slots = new short[waiting.size()];
        for (int i = 0; i < waiting.size(); i++) {
            slots[i] = waiting.get(i).getQueueNumber();
        }

        int toIdx = resolveReorderTargetIndex(req, fromIdx, slots);

        List<Appointment> reordered = new ArrayList<>(waiting);
        Appointment moved = reordered.remove(fromIdx);
        reordered.add(toIdx, moved);

        record QueueChange(Appointment appt, short oldQueue, short newQueue) {}
        List<QueueChange> changes = new ArrayList<>();
        for (int i = 0; i < reordered.size(); i++) {
            Appointment item = reordered.get(i);
            short oldQ = item.getQueueNumber();
            short newQ = slots[i];
            if (oldQ != newQ) {
                if (item.getCallCount() > 0 && newQ > oldQ) {
                    throw new ApiException(HttpStatus.CONFLICT, "PATIENT_BEING_CALLED",
                            "Bệnh nhân ở STT #%d đang được bác sĩ gọi loa vào phòng, không thể đẩy lùi số thứ tự"
                                    .formatted(oldQ));
                }
                changes.add(new QueueChange(item, oldQ, newQ));
            }
        }

        if (!changes.isEmpty()) {
            List<Long> changedIds = changes.stream().map(c -> c.appt().getId()).toList();
            appointments.clearQueueNumbers(changedIds);
            List<Appointment> toSave = new ArrayList<>(changes.size());
            for (QueueChange ch : changes) {
                ch.appt().setQueueNumber(ch.newQueue());
                toSave.add(ch.appt());
            }
            appointments.saveAllAndFlush(toSave);
            publishQueueAfterCommit(id);
        }

        AppointmentRow saved = row(id);
        short movedOldQueue = slots[fromIdx];
        short movedNewQueue = slots[toIdx];

        if (notifications != null && !changes.isEmpty()) {
            String roomPart = saved.roomName() != null ? " (Phòng %s)".formatted(saved.roomName()) : "";
            String doctorPart = saved.doctorName() != null ? saved.doctorName() : "bác sĩ phụ trách";

            for (QueueChange ch : changes) {
                AppointmentRow itemRow = ch.appt().getId().equals(id) ? saved : row(ch.appt().getId());
                notifyAppointmentRecipients(ch.appt(), itemRow, Notification.Type.QUEUE_REORDERED, () ->
                        "Số thứ tự lượt khám mã %s tại %s%s đã được điều phối từ #%s thành #%s."
                                .formatted(itemRow.bookingCode(), doctorPart, roomPart, ch.oldQueue(), ch.newQueue()),
                        staffUserId);
            }

            if (saved.doctorUserId() != null) {
                Appointment firstWaiting = reordered.get(0);
                AppointmentRow firstRow = firstWaiting.getId().equals(id) ? saved : row(firstWaiting.getId());
                String doctorContent = "Lễ tân vừa điều phối STT ca khám%s: %s chuyển từ #%s thành #%s. "
                        .formatted(roomPart, saved.patientName(), movedOldQueue, movedNewQueue)
                        + "Người chờ đầu tiên hiện tại: #%s (%s)."
                        .formatted(slots[0], firstRow.patientName());
                Map<String, Object> doctorPayload = new LinkedHashMap<>();
                doctorPayload.put("appointmentId", saved.id());
                doctorPayload.put("bookingCode", saved.bookingCode());
                doctorPayload.put("oldQueueNumber", movedOldQueue);
                doctorPayload.put("newQueueNumber", movedNewQueue);
                doctorPayload.put("firstQueueNumber", slots[0]);
                doctorPayload.put("firstPatientName", firstRow.patientName());
                notifications.sendInApp(saved.doctorUserId(), Notification.Type.QUEUE_REORDERED,
                        saved.id(), doctorContent, doctorPayload, staffUserId);
            }
        }

        return saved;
    }

    private static int resolveReorderTargetIndex(ReorderQueueRequest req, int fromIdx, short[] slots) {
        return switch (req.action()) {
            case UP -> {
                if (fromIdx == 0) {
                    throw ApiException.badRequest("QUEUE_ALREADY_FIRST", "Bệnh nhân đã ở vị trí đầu hàng đợi chờ");
                }
                yield fromIdx - 1;
            }
            case DOWN -> {
                if (fromIdx == slots.length - 1) {
                    throw ApiException.badRequest("QUEUE_ALREADY_LAST", "Bệnh nhân đã ở vị trí cuối hàng đợi chờ");
                }
                yield fromIdx + 1;
            }
            case TOP -> {
                if (fromIdx == 0) {
                    throw ApiException.badRequest("QUEUE_ALREADY_FIRST", "Bệnh nhân đã ở vị trí đầu hàng đợi chờ");
                }
                yield 0;
            }
            case SET -> {
                Short targetNum = req.targetQueueNumber();
                if (targetNum == null || targetNum <= 0) {
                    throw ApiException.badRequest("QUEUE_TARGET_INVALID", "Nhập số thứ tự đích hợp lệ (> 0)");
                }
                if (targetNum == slots[fromIdx]) {
                    throw ApiException.badRequest("QUEUE_UNCHANGED", "Số thứ tự đích trùng với số thứ tự hiện tại");
                }
                int idx = -1;
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == targetNum) {
                        idx = i;
                        break;
                    }
                }
                if (idx < 0) {
                    throw ApiException.badRequest("QUEUE_TARGET_INVALID",
                            "STT #%d không thuộc nhóm bệnh nhân đang chờ (CHECKED_IN) trong ca này".formatted(targetNum));
                }
                yield idx;
            }
        };
    }

    private void publishQueueAfterCommit(Long appointmentId) {
        if (hub == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    hub.broadcastRefresh(appointmentId);
                }
            });
        } else {
            hub.broadcastRefresh(appointmentId);
        }
    }

    private void notifyAppointmentRecipients(Appointment a, AppointmentRow saved, Notification.Type type,
                                             Supplier<String> contentSupplier, Long staffUserId) {
        if (notifications == null) {
            return;
        }
        Set<Long> userIds = new LinkedHashSet<>();
        patients.ownerUserIdOf(a.getPatientId()).ifPresent(userIds::add);
        if (a.getBookedByUserId() != null) {
            userIds.add(a.getBookedByUserId());
        }
        if (userIds.isEmpty()) {
            return;
        }
        String content = contentSupplier.get();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appointmentId", saved.id());
        if (saved.bookingCode() != null) {
            payload.put("bookingCode", saved.bookingCode());
        }
        for (Long uid : userIds) {
            notifications.sendInApp(uid, type, a.getId(), content, payload, staffUserId);
        }
    }

    private void notifyDoctorSafe(Long doctorUserId, Notification.Type type, Long refId, String content,
                                  String route, Long actorUserId) {
        if (notifications == null || doctorUserId == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appointmentId", refId);
        payload.put("route", route);
        notifications.sendInAppSafe(doctorUserId, type, refId, content, payload, actorUserId);
    }

    private void notifyReceptionistsSafe(Notification.Type type, Long refId, String content,
                                         String route, Long actorUserId) {
        if (notifications == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appointmentId", refId);
        payload.put("route", route);
        notifications.sendInAppToRoleSafe(vn.medischedule.auth.domain.RoleCode.RECEPTIONIST,
                type, refId, content, payload, actorUserId);
    }

    /**
     * Điều phối lịch hẹn của ca bác sĩ báo bận đột xuất (R3 — AC-15, TL Action Item #3):
     *   - Hỗ trợ cả lịch BOOKED (chưa check-in, ở hôm nay hoặc các ngày tới) và CHECKED_IN (hôm nay).
     *   - BOOKED giữ nguyên trạng thái BOOKED và queueNumber = null; CHECKED_IN cấp queueNumber mới cuối hàng bác sĩ đích.
     */
    public AppointmentRow reassignForUnavailableShift(Long id, ReassignRequest req) {
        Appointment a = appointments.lockById(id)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        if (a.getStatus() != Appointment.Status.BOOKED && a.getStatus() != Appointment.Status.CHECKED_IN) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_REASSIGNABLE",
                    "Chỉ đổi bác sĩ được cho lịch hẹn Đã đặt (BOOKED) hoặc Đã check-in (CHECKED_IN)");
        }
        LocalDate date = a.getVisitDate();
        LocalDate today = LocalDate.now(clock);
        if (date == null || date.isBefore(today)) {
            throw ApiException.badRequest("PAST_DATE", "Không thể điều phối lịch hẹn của ngày đã qua");
        }
        WorkShiftResponse ws = schedule.shiftInfo(a.getWorkShiftId());
        LocalTime nowTime = LocalTime.now(clock);
        if (date.equals(today) && !ws.endTime().isAfter(nowTime)) {
            throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
        }
        BookingDoctorInfo targetDoctor = catalog.bookingDoctor(req.doctorUserId());
        if (!schedule.isAssigned(date, a.getWorkShiftId(), req.doctorUserId())) {
            throw ApiException.badRequest("NOT_ON_SHIFT", "Bác sĩ đích không trực ở buổi này");
        }
        if (schedule.doctorsOnShift(date, a.getWorkShiftId(), null).stream()
                .noneMatch(d -> d.userId().equals(req.doctorUserId()))) {
            throw new ApiException(HttpStatus.CONFLICT, "TARGET_DOCTOR_UNAVAILABLE",
                    "Bác sĩ đích hiện đang báo bận ở buổi này");
        }
        if (targetDoctor.staffId().equals(a.getDoctorId())) {
            throw ApiException.badRequest("SAME_DOCTOR", "Lịch hẹn đã thuộc bác sĩ này");
        }

        ClinicShift targetShift = schedule.lockOrCreateClinicShift(targetDoctor.staffId(), date, ws,
                targetDoctor.roomId(), targetDoctor.slotMinutes());

        if (a.getChannel() != Appointment.Channel.WALK_IN) {
            LocalTime time;
            if (req.startTime() != null) {
                time = req.startTime().truncatedTo(ChronoUnit.MINUTES);
                if (!grid(targetShift).contains(time)
                        || (date.equals(today) && !slotSelectableToday(time, targetShift.slotMinutes(), nowTime, true))) {
                    throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ hoặc đã qua, vui lòng chọn lại");
                }
            } else {
                Set<LocalTime> taken = takenTimes(targetDoctor.staffId(), date);
                time = grid(targetShift).stream()
                        .filter(t -> !taken.contains(t)
                                && (!date.equals(today) || slotSelectableToday(t, targetShift.slotMinutes(), nowTime, true)))
                        .findFirst()
                        .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL",
                                "Ca khám của bác sĩ đích không còn ô giờ trống"));
            }
            if (appointments.countScheduledInShift(targetShift.id()) >= targetShift.maxPatients()) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Ca khám của bác sĩ đích đã kín chỗ hẹn");
            }
            a.setStartAt(date.atTime(time).atZone(CLINIC_ZONE).toOffsetDateTime());
        } else {
            a.setStartAt(OffsetDateTime.now(clock));
        }

        a.setShiftId(targetShift.id());
        a.setDoctorId(targetDoctor.staffId());
        a.setSpecialtyId(targetDoctor.specialtyId());
        if (a.getStatus() == Appointment.Status.CHECKED_IN) {
            short nextQueue = (short) (appointments.maxQueueNumber(targetShift.id()) + 1);
            a.setQueueNumber(nextQueue);
        } else {
            a.setQueueNumber(null);
        }
        a.setDesignationFee(BigDecimal.ZERO);
        saveFlushCatchingSlotTaken(a);
        AppointmentRow saved = row(id);
        String patientLabel = saved.patientName() != null ? saved.patientName() : a.getBookerPhone();
        String queuePart = saved.queueNumber() != null ? " · STT #%s".formatted(saved.queueNumber()) : "";
        notifyDoctorSafe(saved.doctorUserId(), Notification.Type.APPOINTMENT_REASSIGNED, saved.id(),
                "BN %s (mã %s) được điều phối sang ca của bạn%s."
                        .formatted(patientLabel, saved.bookingCode(), queuePart),
                "/doctor", null);
        return saved;
    }

    /** Danh sách lịch hẹn đang bị ảnh hưởng trong buổi trực của bác sĩ báo bận (R3 — AC-14, AC-15). */
    @Transactional(readOnly = true)
    public List<AppointmentRow> listAffectedForShift(Long doctorStaffId, LocalDate date, Long workShiftId) {
        if (doctorStaffId == null || date == null || workShiftId == null) {
            return List.of();
        }
        return appointments.findAffectedByDoctorAndShift(doctorStaffId, date, workShiftId).stream()
                .map(AppointmentService::toRow)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Integer> activeCountsByShift(Long doctorStaffId, LocalDate from, LocalDate to) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (AppointmentRepository.ShiftAppointmentBucketView b :
                appointments.countActiveByDoctorAndRange(doctorStaffId, from, to)) {
            map.put(b.getVisitDate() + ":" + b.getWorkShiftId(), b.getActiveCount());
        }
        return map;
    }

    @Override
    @Transactional(readOnly = true)
    public int countActiveInShift(Long doctorStaffId, LocalDate date, Long workShiftId) {
        return appointments.countActiveByDoctorAndShift(doctorStaffId, date, workShiftId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompletedVisitIncomeSource> findCompletedVisits(Long doctorStaffId, LocalDate monthStart, LocalDate monthEnd) {
        return appointments.findCompletedVisitsForIncome(doctorStaffId, monthStart, monthEnd).stream()
                .map(v -> new CompletedVisitIncomeSource(
                        v.getAppointmentId(),
                        v.getBookingCode(),
                        LocalDate.parse(v.getVisitDate()),
                        v.getPatientName(),
                        v.getSpecialtyName(),
                        Boolean.TRUE.equals(v.getDesignated()),
                        v.getDesignationFee(),
                        v.getConsultFee()))
                .toList();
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
                        ws.endTime().toString().substring(0, 5), 0, 0, 0, 0, new ArrayList<>()));
            }
        }

        for (QueueRowView r : appointments.findQueueRows(today, wsFilter, spFilter)) {
            CardKey key = new CardKey(r.getWorkShiftId(), r.getDoctorUserId());
            DoctorQueueCard card = cards.get(key);
            if (card == null) {
                card = new DoctorQueueCard(
                        r.getDoctorUserId(), r.getDoctorName(), r.getSpecialtyId(), r.getSpecialtyName(), r.getRoomName(),
                        r.getWorkShiftId(), r.getWorkShiftName(), r.getWorkShiftStart(), r.getWorkShiftEnd(),
                        0, 0, 0, 0, new ArrayList<>());
                cards.put(key, card);
            } else if (r.getRoomName() != null && !r.getRoomName().equals(card.roomName())) {
                // Ưu tiên tên phòng thực tế của ca khám (shift) đã mở nếu khác phòng mặc định hiện tại của khoa
                card = new DoctorQueueCard(
                        card.doctorUserId(), card.doctorName(), card.specialtyId(), card.specialtyName(), r.getRoomName(),
                        card.workShiftId(), card.workShiftName(), card.workShiftStart(), card.workShiftEnd(),
                        0, 0, 0, 0, card.items());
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
                    waited, warn, r.getStatus(), r.getSymptoms(),
                    r.getCallCount() == null ? 0 : r.getCallCount(), clinicTime(r.getLastCalledAt())));
        }

        return cards.values().stream().map(c -> {
            int w = (int) c.items().stream().filter(i -> "CHECKED_IN".equals(i.status())).count();
            int ip = (int) c.items().stream().filter(i -> "IN_PROGRESS".equals(i.status())).count();
            int dn = (int) c.items().stream().filter(i -> "DONE".equals(i.status())).count();
            int ns = (int) c.items().stream().filter(i -> "NO_SHOW".equals(i.status())).count();
            return new DoctorQueueCard(c.doctorUserId(), c.doctorName(), c.specialtyId(), c.specialtyName(),
                    c.roomName(), c.workShiftId(), c.workShiftName(), c.workShiftStart(), c.workShiftEnd(),
                    w, ip, dn, ns, List.copyOf(c.items()));
        }).toList();
    }

    // ---------- Nội bộ ----------

    private record Context(WorkShiftResponse workShift, BookingDoctorInfo doctor) {}

    /** Dữ liệu một lịch cần lưu; startTime null + có bác sĩ = tự xếp giờ trống sớm nhất. */
    private record Draft(LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId, LocalTime startTime,
                         String phone, Appointment.Channel channel, Long createdByUserId, String symptoms,
                         Long bookedByUserId) {}

    /** Kiểm ngày, buổi, phân ca và thông tin bác sĩ dùng chung cho lưới giờ và đặt hộ. */
    private Context context(LocalDate date, Long workShiftId, Long doctorUserId) {
        WorkShiftResponse ws = checkDateAndShift(date, workShiftId);
        BookingDoctorInfo doctor = catalog.bookingDoctor(doctorUserId);
        if (!schedule.isAssigned(date, workShiftId, doctorUserId)) {
            throw ApiException.badRequest("NOT_ON_SHIFT", "Bác sĩ không trực buổi này");
        }
        if (schedule.isDoctorUnavailable(date, workShiftId, doctor.staffId())) {
            throw new ApiException(HttpStatus.CONFLICT, "DOCTOR_UNAVAILABLE_ON_SHIFT",
                    "Bác sĩ đang báo bận đột xuất ở buổi khám này");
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

    /**
     * Tính khung giờ dự kiến tiếp theo cho khách vãng lai / check-in vào hàng đợi theo thời lượng slot của ca.
     * Ví dụ khung 19:00 đang có 1 người khám + 1 người chờ (slot 10p) -> đẩy lên 19:20 và bỏ qua các ô đã đặt.
     */
    private OffsetDateTime nextQueueStartAt(ClinicShift shift, LocalDate visitDate, OffsetDateTime now) {
        int slot = Math.max(1, shift.slotMinutes());
        List<LocalTime> gridTimes = grid(shift);
        LocalTime nowTime = now.atZoneSameInstant(CLINIC_ZONE).toLocalTime();
        long aheadCount = Math.max(0L, appointments.countInQueueInShift(shift.id()));

        List<OffsetDateTime> activeStarts = appointments.findActiveStartAtInShift(shift.id());
        Set<OffsetDateTime> takenNormalized = new HashSet<>();
        OffsetDateTime maxActive = null;
        for (OffsetDateTime at : activeStarts) {
            if (at == null) continue;
            OffsetDateTime norm = at.atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime().truncatedTo(ChronoUnit.MINUTES);
            takenNormalized.add(norm);
            if (maxActive == null || norm.isAfter(maxActive)) {
                maxActive = norm;
            }
        }

        if (!gridTimes.isEmpty()) {
            int baseIdx = 0;
            for (int i = 0; i < gridTimes.size(); i++) {
                if (!gridTimes.get(i).isAfter(nowTime)) {
                    baseIdx = i;
                } else {
                    break;
                }
            }
            int startIdx = (int) Math.min((long) gridTimes.size(), baseIdx + aheadCount);
            for (int i = startIdx; i < gridTimes.size(); i++) {
                OffsetDateTime candidate = visitDate.atTime(gridTimes.get(i)).atZone(CLINIC_ZONE).toOffsetDateTime();
                if (!takenNormalized.contains(candidate.truncatedTo(ChronoUnit.MINUTES))) {
                    return candidate;
                }
            }
        }

        OffsetDateTime fallback = now.truncatedTo(ChronoUnit.MINUTES);
        if (maxActive != null && !maxActive.plusMinutes(slot).isBefore(fallback)) {
            fallback = maxActive.plusMinutes(slot);
        }
        while (takenNormalized.contains(fallback.truncatedTo(ChronoUnit.MINUTES))) {
            fallback = fallback.plusMinutes(1);
        }
        return fallback;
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
            throw translateConflict(e);
        }
    }

    /** Vi phạm unique của lịch hẹn → lỗi nghiệp vụ; lỗi khác giữ nguyên. */
    private static RuntimeException translateConflict(DataIntegrityViolationException e) {
        String cause = String.valueOf(e.getMostSpecificCause().getMessage());
        if (cause.contains("uq_appointment_doctor_slot")) {
            return new ApiException(HttpStatus.CONFLICT, "SLOT_TAKEN", "Giờ này vừa có người đặt, vui lòng chọn giờ khác");
        }
        if (cause.contains("uq_appointment_shift_queue")) {
            return new ApiException(HttpStatus.CONFLICT, "QUEUE_CONFLICT", "Số thứ tự vừa thay đổi, vui lòng thử lại");
        }
        return e;
    }

    /**
     * Giới hạn lịch chờ theo SĐT người đặt: tối đa `booking.max_pending_per_phone` lịch Đã đặt trong cùng một ngày khám;
     * không giới hạn tổng số ngày. Khách/bệnh nhân tự đặt không thấy lịch quầy đặt
     * hộ cho hồ sơ ngoài tài khoản (spec patient-history GĐ-02), nên thông báo nói rõ có thể gồm lịch phòng khám đặt hộ.
     */
    private void checkPendingLimit(String phone, LocalDate visitDate, Appointment.Channel channel) {
        checkPendingLimit(phone, visitDate, channel, null);
    }

    /** excludeId: lịch đang đổi — không tính chính nó vào giới hạn theo ngày (đổi lịch AC-12). */
    private void checkPendingLimit(String phone, LocalDate visitDate, Appointment.Channel channel, Long excludeId) {
        boolean staff = channel == Appointment.Channel.STAFF;
        String clinicHint = staff ? "" : " (có thể gồm lịch phòng khám đặt hộ)";
        int perDay = settings.intValue(MAX_PENDING_KEY, MAX_PENDING_DEFAULT);
        long pending = excludeId == null ? appointments.countPendingOn(phone, visitDate)
                : appointments.countPendingOnExcluding(phone, visitDate, excludeId);
        if (pending >= perDay) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_PENDING",
                    "Số điện thoại này đã có %d lịch đang chờ khám ngày %s%s.%s".formatted(perDay,
                            visitDate.format(DAY_FORMAT), clinicHint,
                            staff ? "" : " Vui lòng chọn ngày khác hoặc liên hệ phòng khám để hủy, đổi lịch."));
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

    private WebBookingResponse webRow(Long id) {
        AppointmentRow r = row(id);
        return new WebBookingResponse(r.bookingCode(), r.visitDate(), r.workShiftName(), r.workShiftStart(),
                r.workShiftEnd(), r.startAt(), r.doctorName(), r.specialtyName(), r.patientName(), r.phone());
    }

    private static AppointmentRow toRow(AppointmentRowView v) {
        return new AppointmentRow(v.getId(), v.getBookingCode(), LocalDate.parse(v.getVisitDate()), v.getWorkShiftId(),
                v.getWorkShiftName(), v.getWorkShiftStart(), v.getWorkShiftEnd(), clinicTime(v.getStartAt()),
                clinicTime(v.getEndAt()), v.getStatus(), v.getChannel(), Boolean.TRUE.equals(v.getDesignated()),
                v.getPatientId(), v.getPatientCode(), v.getPatientName(), v.getPhone(), v.getAllergyNote(),
                v.getDoctorUserId(), v.getDoctorName(), v.getSpecialtyId(), v.getSpecialtyName(), v.getRoomName(),
                v.getQueueNumber(), clinicTime(v.getCheckedInAt()), v.getCreatedByName(), v.getCancelReason(),
                clinicTime(v.getCreatedAt()), v.getSymptoms(),
                v.getRescheduleCount() == null ? 0 : v.getRescheduleCount(),
                clinicTime(v.getConfirmedAt()), v.getConfirmedByName(), v.getConfirmNote());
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

    /** Acquire cùng advisory lock theo SĐT để job nhắc tái khám kiểm lại và gửi không dẫm lịch vừa tạo. */
    @Transactional
    public void lockPhoneForReminder(String phone) {
        if (phone != null && !phone.isBlank()) appointments.lockPhone(phone.trim());
    }
}
