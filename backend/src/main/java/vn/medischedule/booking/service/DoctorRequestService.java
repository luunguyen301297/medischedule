package vn.medischedule.booking.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.booking.domain.DoctorRequest;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.dto.AppointmentDtos.StaffBookingRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.DoctorRequestResponse;
import vn.medischedule.booking.dto.DoctorRequestDtos.GuestDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.PatientDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.RejectDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.ScheduleDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.StaffDoctorRequestRow;
import vn.medischedule.booking.repository.DoctorRequestRepository;
import vn.medischedule.booking.repository.DoctorRequestRepository.StaffDoctorRequestView;
import vn.medischedule.clinic.dto.ClinicDtos.PublicDoctor;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.WorkScheduleService;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Yêu cầu đặt đích danh bác sĩ (ngày + buổi), chờ nhân sự xếp ca. Chống spam theo SĐT:
 * không trùng (bác sĩ, ngày, buổi) khi còn chờ, tối đa {@link #MAX_PENDING} yêu cầu chờ.
 */
@Service
@Transactional
public class DoctorRequestService {

    static final int MAX_PENDING = 3;
    static final int MAX_PAGE_SIZE = 100;
    /** Chọn được hôm nay → hôm nay + 6 (giống dải ngày của form đặt lịch). */
    static final int DAYS_AHEAD = 6;
    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final DoctorRequestRepository requests;
    private final ClinicCatalogService catalog;
    private final WorkScheduleService schedule;
    private final AuthService auth;
    private final AppointmentService appointments;
    private final NotificationService notifications;
    private final PatientService patients;

    /** Đổi được trong test. */
    Clock clock = Clock.system(CLINIC_ZONE);

    @Autowired
    public DoctorRequestService(DoctorRequestRepository requests, ClinicCatalogService catalog,
                                WorkScheduleService schedule, AuthService auth, AppointmentService appointments,
                                NotificationService notifications, PatientService patients) {
        this.requests = requests;
        this.catalog = catalog;
        this.schedule = schedule;
        this.auth = auth;
        this.appointments = appointments;
        this.notifications = notifications;
        this.patients = patients;
    }

    DoctorRequestService(DoctorRequestRepository requests, ClinicCatalogService catalog,
                         WorkScheduleService schedule, AuthService auth, AppointmentService appointments) {
        this(requests, catalog, schedule, auth, appointments, null, null);
    }

    DoctorRequestService(DoctorRequestRepository requests, ClinicCatalogService catalog,
                         WorkScheduleService schedule, AuthService auth) {
        this(requests, catalog, schedule, auth, null, null, null);
    }

    public DoctorRequestResponse createForGuest(GuestDoctorRequest req) {
        return create(req.doctorUserId(), req.date(), req.workShiftId(), req.fullName().trim(), req.phone().trim(),
                req.symptoms(), null);
    }

    /** Họ tên / SĐT lấy từ tài khoản, không nhận từ client. */
    public DoctorRequestResponse createForPatient(Long userId, PatientDoctorRequest req) {
        UserResponse me = auth.get(userId);
        if (me.phone() == null || me.phone().isBlank()) {
            throw ApiException.badRequest("PHONE_REQUIRED", "Tài khoản chưa có số điện thoại, vui lòng cập nhật trước khi đặt");
        }
        return create(req.doctorUserId(), req.date(), req.workShiftId(), me.fullName(), me.phone(), req.symptoms(), userId);
    }

    private DoctorRequestResponse create(Long doctorUserId, LocalDate date, Long shiftId, String fullName, String phone,
                                         String symptoms, Long bookerUserId) {
        PublicDoctor doctor = catalog.publicDoctors().stream()
                .filter(d -> d.userId().equals(doctorUserId)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("DOCTOR_UNAVAILABLE", "Bác sĩ hiện không nhận đặt lịch"));
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today) || date.isAfter(today.plusDays(DAYS_AHEAD))) {
            throw ApiException.badRequest("DATE_OUT_OF_RANGE", "Chỉ đặt được trong 7 ngày tới");
        }
        WorkShiftResponse shift = schedule.activeShifts().stream()
                .filter(s -> s.id().equals(shiftId)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("SHIFT_INVALID", "Buổi khám không còn mở"));
        if (date.equals(today) && !shift.endTime().isAfter(LocalTime.now(clock))) {
            throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
        }

        requests.lockPhone(phone);
        if (requests.existsByPhoneAndDoctorUserIdAndRequestedDateAndWorkShiftIdAndStatus(
                phone, doctorUserId, date, shiftId, DoctorRequest.Status.PENDING)) {
            throw duplicate();
        }
        if (requests.countByPhoneAndStatus(phone, DoctorRequest.Status.PENDING) >= MAX_PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_PENDING",
                    "Bạn đang có %d yêu cầu chờ xếp ca, vui lòng chờ phòng khám liên hệ".formatted(MAX_PENDING));
        }

        DoctorRequest r = new DoctorRequest();
        r.setDoctorUserId(doctorUserId);
        r.setRequestedDate(date);
        r.setWorkShiftId(shiftId);
        r.setFullName(fullName);
        r.setPhone(phone);
        r.setSymptoms(symptoms == null || symptoms.isBlank() ? null : symptoms.trim());
        r.setBookerUserId(bookerUserId);
        try {
            r = requests.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_doctor_request_pending")) {
                throw duplicate();
            }
            throw e;
        }
        if (notifications != null) {
            String content = "Yêu cầu đặt %s ngày %s (%s) từ %s."
                    .formatted(doctor.fullName(), date.format(DAY_FORMAT), shift.name(), fullName);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("requestId", r.getId());
            payload.put("route", "/admin/reception?tab=doctor-requests");
            notifications.sendInAppToRoleSafe(vn.medischedule.auth.domain.RoleCode.RECEPTIONIST,
                    Notification.Type.DOCTOR_REQUEST_CREATED, r.getId(), content, payload, bookerUserId);
        }
        return new DoctorRequestResponse(r.getId(), doctorUserId, doctor.fullName(), date, shift.name(), shift.startTime(),
                shift.endTime(), fullName, phone, r.getSymptoms(), r.getStatus().name(), r.getCreatedAt());
    }

    private static ApiException duplicate() {
        return new ApiException(HttpStatus.CONFLICT, "REQUEST_EXISTS", "Bạn đã gửi yêu cầu này, phòng khám sẽ liên hệ");
    }

    // ---------- Phía Lễ tân / Quản trị (Tab 3 màn Lễ tân) ----------

    /** Số yêu cầu Chờ xếp ca từ hôm nay trở đi cho huy hiệu Tab 3 (AC-01). */
    @Transactional(readOnly = true)
    public long pendingCount() {
        return requests.countPendingFrom(LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public Page<StaffDoctorRequestRow> listForStaff(String status, String q, int page, int size) {
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !isStatus(st)) {
            throw ApiException.badRequest("STATUS_INVALID", "Trạng thái yêu cầu không hợp lệ");
        }
        String term = q == null ? "" : q.trim();
        String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String prefix = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int pageNo = Math.max(page, 0);
        List<StaffDoctorRequestRow> rows = requests.searchForStaff(st, term, like, prefix, pageSize, (long) pageNo * pageSize)
                .stream().map(DoctorRequestService::toStaffRow).toList();
        long total = requests.countForStaff(st, term, like, prefix);
        return new PageImpl<>(rows, PageRequest.of(pageNo, pageSize), total);
    }

    /**
     * Xếp lịch chính thức từ yêu cầu đặt bác sĩ (AC-22, AC-23): tạo Appointment trạng thái BOOKED (channel STAFF,
     * designated = true) và chuyển yêu cầu sang SCHEDULED. Nếu lịch hẹn bị hủy sau đó, yêu cầu vẫn giữ SCHEDULED.
     */
    public StaffDoctorRequestRow scheduleByStaff(Long staffUserId, Long requestId, ScheduleDoctorRequest req) {
        DoctorRequest r = requests.lockById(requestId)
                .orElseThrow(() -> ApiException.notFound("REQUEST_NOT_FOUND", "Yêu cầu đặt bác sĩ không tồn tại"));
        if (r.getStatus() != DoctorRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_HANDLED", "Yêu cầu này đã được xử lý trước đó");
        }
        // Khi lễ tân tạo hồ sơ mới từ yêu cầu: dùng createAtReception thay vì findOrCreate tự gộp mù nếu lễ tân chủ đích tạo mới
        AppointmentRow created = appointments.createFromDoctorRequest(staffUserId,
                new StaffBookingRequest(req.date(), req.workShiftId(), null, req.doctorUserId(), req.startTime(),
                        req.phone(), req.patientId(), req.newPatient(), r.getSymptoms()),
                r.getBookerUserId());
        r.setStatus(DoctorRequest.Status.SCHEDULED);
        r.setAppointmentId(created.id());
        r.setHandledByUserId(staffUserId);
        r.setHandledAt(OffsetDateTime.now(clock));
        requests.flush();
        if (notifications != null) {
            Set<Long> userIds = new LinkedHashSet<>();
            if (r.getBookerUserId() != null) {
                userIds.add(r.getBookerUserId());
            }
            if (patients != null && created.patientId() != null) {
                patients.ownerUserIdOf(created.patientId()).ifPresent(userIds::add);
            }
            if (!userIds.isEmpty()) {
                String when = created.startAt() != null
                        ? "%s ngày %s".formatted(created.startAt().format(TIME_FORMAT), created.visitDate().format(DAY_FORMAT))
                        : created.visitDate().format(DAY_FORMAT);
                String doctorLabel = created.doctorName() != null ? created.doctorName() : "bác sĩ";
                String content = "Yêu cầu đặt khám %s đã được xếp lịch mã %s lúc %s."
                        .formatted(doctorLabel, created.bookingCode(), when);
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("appointmentId", created.id());
                if (created.bookingCode() != null) {
                    payload.put("bookingCode", created.bookingCode());
                }
                payload.put("requestId", r.getId());
                for (Long uid : userIds) {
                    notifications.sendInApp(uid, Notification.Type.DOCTOR_REQUEST_SCHEDULED, created.id(),
                            content, payload, staffUserId);
                }
            }
        }
        return staffRow(requestId);
    }

    /** Từ chối yêu cầu đặt bác sĩ kèm lý do bắt buộc (AC-24). */
    public StaffDoctorRequestRow rejectByStaff(Long staffUserId, Long requestId, RejectDoctorRequest req) {
        DoctorRequest r = requests.lockById(requestId)
                .orElseThrow(() -> ApiException.notFound("REQUEST_NOT_FOUND", "Yêu cầu đặt bác sĩ không tồn tại"));
        if (r.getStatus() != DoctorRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_HANDLED", "Yêu cầu này đã được xử lý trước đó");
        }
        String reason = req.reason().trim();
        r.setStatus(DoctorRequest.Status.REJECTED);
        r.setRejectReason(reason);
        r.setHandledByUserId(staffUserId);
        r.setHandledAt(OffsetDateTime.now(clock));
        requests.flush();
        if (notifications != null && r.getBookerUserId() != null) {
            String content = "Yêu cầu đặt bác sĩ ngày %s chưa thể xếp lịch. Lý do: %s."
                    .formatted(r.getRequestedDate().format(DAY_FORMAT), reason);
            notifications.sendInApp(r.getBookerUserId(), Notification.Type.DOCTOR_REQUEST_REJECTED, r.getId(),
                    content, Map.of("requestId", r.getId()), staffUserId);
        }
        return staffRow(requestId);
    }

    private StaffDoctorRequestRow staffRow(Long id) {
        return requests.findStaffRow(id).map(DoctorRequestService::toStaffRow)
                .orElseThrow(() -> ApiException.notFound("REQUEST_NOT_FOUND", "Yêu cầu đặt bác sĩ không tồn tại"));
    }

    private static StaffDoctorRequestRow toStaffRow(StaffDoctorRequestView v) {
        return new StaffDoctorRequestRow(v.getId(), v.getDoctorUserId(), v.getDoctorName(), v.getSpecialtyId(),
                v.getSpecialtyName(), LocalDate.parse(v.getRequestedDate()), v.getWorkShiftId(), v.getWorkShiftName(),
                v.getWorkShiftStart(), v.getWorkShiftEnd(), v.getFullName(), v.getPhone(), v.getSymptoms(),
                v.getStatus(), v.getRejectReason(), v.getAppointmentId(), v.getBookingCode(),
                clinicTime(v.getHandledAt()), clinicTime(v.getCreatedAt()));
    }

    private static OffsetDateTime clinicTime(Instant at) {
        return at == null ? null : at.atZone(CLINIC_ZONE).toOffsetDateTime();
    }

    private static boolean isStatus(String s) {
        for (DoctorRequest.Status st : DoctorRequest.Status.values()) {
            if (st.name().equals(s)) {
                return true;
            }
        }
        return false;
    }
}
