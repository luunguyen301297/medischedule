package vn.medischedule.booking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.AppointmentDtos.ShiftDoctorLoad;
import vn.medischedule.booking.dto.AppointmentDtos.Slot;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorQueueBoard;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorQueueItem;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorTransferRequest;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorVisitContext;
import vn.medischedule.booking.dto.DoctorQueueDtos.ShiftOption;
import vn.medischedule.booking.dto.DoctorQueueDtos.TransferDoctorOption;
import vn.medischedule.booking.dto.DoctorQueueDtos.TransferOptionsResponse;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.DoctorQueueRowView;
import vn.medischedule.booking.repository.AppointmentRepository.DoctorTakenSlotView;
import vn.medischedule.booking.repository.AppointmentRepository.VisitContextView;
import vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.schedule.dto.ScheduleDtos.ClinicShift;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.WorkScheduleService;
import vn.medischedule.system.service.AuditLogService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hàng đợi phòng khám dành cho Bác sĩ (D3): gọi số tiếp theo, nhắc gọi loa, đánh dấu vắng mặt sau 3 lần gọi,
 * chuyển bác sĩ/phòng khám khác cùng buổi và cung cấp ngữ cảnh lượt khám (kèm khóa dòng) cho module emr / pharmacy.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DoctorQueueService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final short MIN_CALLS_FOR_NO_SHOW = 3;

    private final AppointmentRepository appointments;
    private final AppointmentService appointmentService;
    private final WorkScheduleService schedule;
    private final ClinicCatalogService catalog;
    private final AuditLogService audit;
    private final QueueEventHub hub;

    Clock clock = Clock.system(CLINIC_ZONE);

    @Transactional(readOnly = true)
    public DoctorQueueBoard board(Long doctorUserId, LocalDate date, Long workShiftId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        LocalDate targetDate = date == null ? LocalDate.now(clock) : date;
        long wsFilter = workShiftId == null ? 0L : workShiftId;

        List<ShiftOption> shifts = schedule.activeShifts().stream()
                .filter(ws -> schedule.isAssigned(targetDate, ws.id(), doctorUserId))
                .map(ws -> new ShiftOption(ws.id(), ws.name(),
                        ws.startTime().toString().substring(0, 5),
                        ws.endTime().toString().substring(0, 5)))
                .toList();

        List<DoctorQueueItem> items = appointments.findDoctorQueueRows(targetDate, doc.staffId(), wsFilter)
                .stream()
                .map(DoctorQueueService::toItem)
                .toList();

        int waiting = 0;
        int inProgress = 0;
        int done = 0;
        int noShow = 0;
        for (DoctorQueueItem item : items) {
            switch (item.status()) {
                case "CHECKED_IN" -> waiting++;
                case "IN_PROGRESS" -> inProgress++;
                case "DONE" -> done++;
                case "NO_SHOW" -> noShow++;
                default -> {}
            }
        }
        return new DoctorQueueBoard(targetDate, doc.userId(), doc.staffId(), doc.fullName(), doc.specialtyName(),
                shifts, waiting, inProgress, done, noShow, items);
    }

    /** Gọi bệnh nhân CHECKED_IN đầu hàng đợi hôm nay vào khám (D3 AC-05, AC-06). */
    public DoctorQueueItem callNext(Long doctorUserId, Long workShiftId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        ensureNotBusy(doc.staffId());
        LocalDate today = LocalDate.now(clock);
        Appointment next = (workShiftId != null
                ? appointments.findFirstByDoctorIdAndVisitDateAndWorkShiftIdAndStatusOrderByQueueNumberAscIdAsc(
                        doc.staffId(), today, workShiftId, Appointment.Status.CHECKED_IN)
                : appointments.findFirstByDoctorIdAndVisitDateAndStatusOrderByQueueNumberAscIdAsc(
                        doc.staffId(), today, Appointment.Status.CHECKED_IN))
                .orElseThrow(() -> ApiException.notFound("QUEUE_EMPTY", "Không còn bệnh nhân đang chờ trong hàng đợi"));
        return startExamination(doc, next.getId());
    }

    /** Gọi một bệnh nhân CHECKED_IN cụ thể vào phòng khám (D3 AC-05, AC-06). */
    public DoctorQueueItem callAppointment(Long doctorUserId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        ensureNotBusy(doc.staffId());
        return startExamination(doc, appointmentId);
    }

    /** Nhắc gọi loa (1 → 2 → 3+ lần); cho phép trên CHECKED_IN hôm nay hoặc ca đang IN_PROGRESS (D3 AC-07). */
    public DoctorQueueItem recallPatient(Long doctorUserId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        Appointment a = lockOwned(doc.staffId(), appointmentId);
        LocalDate today = LocalDate.now(clock);
        if (a.getStatus() == Appointment.Status.CHECKED_IN && !today.equals(a.getVisitDate())) {
            throw ApiException.badRequest("NOT_TODAY", "Chỉ nhắc gọi được bệnh nhân chờ của ngày hôm nay");
        }
        if (a.getStatus() != Appointment.Status.CHECKED_IN && a.getStatus() != Appointment.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS",
                    "Chỉ nhắc gọi được bệnh nhân đang chờ hoặc đang khám");
        }
        a.setCallCount((short) (a.getCallCount() + 1));
        a.setLastCalledAt(OffsetDateTime.now(clock));
        appointments.saveAndFlush(a);
        publishAfterCommit(a.getId());
        return itemById(doc.staffId(), today, a.getId());
    }

    /**
     * Đánh dấu vắng mặt sau tối thiểu 3 lần gọi đối với ca hôm nay, hoặc đóng ca IN_PROGRESS tồn đọng từ ngày cũ
     * chưa có tài liệu lâm sàng đã ký (D3 AC-07, AC-08).
     */
    public DoctorQueueItem markNoShow(Long doctorUserId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        Appointment a = lockOwned(doc.staffId(), appointmentId);
        LocalDate today = LocalDate.now(clock);
        boolean isPastStaleInProgress = a.getStatus() == Appointment.Status.IN_PROGRESS && a.getVisitDate().isBefore(today);

        if (!isPastStaleInProgress && !today.equals(a.getVisitDate())) {
            throw ApiException.badRequest("NOT_TODAY", "Chỉ thao tác được trên lượt khám của ngày hôm nay");
        }
        if (a.getStatus() != Appointment.Status.CHECKED_IN && a.getStatus() != Appointment.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS",
                    "Chỉ đánh dấu vắng mặt cho bệnh nhân đang chờ hoặc đang gọi vào phòng");
        }
        if (appointments.hasLockedClinicalDocuments(a.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "VISIT_HAS_SIGNED_DOCUMENT",
                    "Lượt khám đã ký đơn thuốc hoặc bệnh án, không thể đánh dấu vắng mặt");
        }
        if (!isPastStaleInProgress && a.getCallCount() < MIN_CALLS_FOR_NO_SHOW) {
            throw new ApiException(HttpStatus.CONFLICT, "CALL_COUNT_INSUFFICIENT",
                    "Cần gọi bệnh nhân đủ 3 lần trước khi đánh dấu vắng mặt");
        }
        a.setStatus(Appointment.Status.NO_SHOW);
        if (a.getStartedAt() != null) {
            a.setStartedAt(null);
        }
        appointments.saveAndFlush(a);
        publishAfterCommit(a.getId());
        return itemById(doc.staffId(), a.getVisitDate(), a.getId());
    }

    /** Danh sách bác sĩ trực cùng buổi hôm nay + ô giờ trống tính gom O(1) SQL (D3 AC-09). */
    @Transactional(readOnly = true)
    public TransferOptionsResponse transferOptions(Long doctorUserId, Long appointmentId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(doctorUserId);
        Appointment a = appointments.findById(appointmentId)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại"));
        LocalDate today = LocalDate.now(clock);
        if (!doc.staffId().equals(a.getDoctorId()) || !today.equals(a.getVisitDate())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_APPOINTMENT",
                    "Bạn không phụ trách lượt khám hôm nay này");
        }
        if (a.getStatus() != Appointment.Status.CHECKED_IN && a.getStatus() != Appointment.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_TRANSFERRABLE",
                    "Chỉ chuyển phòng cho bệnh nhân đang chờ hoặc đang khám");
        }
        if (appointments.hasLockedClinicalDocuments(a.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "VISIT_HAS_SIGNED_DOCUMENT",
                    "Lượt khám đã ký đơn thuốc hoặc bệnh án, không thể chuyển phòng");
        }
        WorkShiftResponse ws = schedule.shiftInfo(a.getWorkShiftId());
        boolean walkIn = a.getChannel() == Appointment.Channel.WALK_IN;
        List<ShiftDoctorLoad> candidates = appointmentService.shiftDoctors(today, a.getWorkShiftId(), null).stream()
                .filter(d -> !doctorUserId.equals(d.userId()))
                .toList();
        if (candidates.isEmpty()) {
            return new TransferOptionsResponse(a.getId(), a.getChannel().name(), ws.id(), ws.name(), List.of());
        }

        Map<Long, BookingDoctorInfo> bookableByUser = walkIn ? Map.of() : catalog.bookingDoctorsByUser();
        Map<Long, ClinicShift> savedShiftsByStaff = walkIn ? Map.of() : schedule.clinicShiftsByDoctor(today, a.getWorkShiftId());
        Map<Long, Set<LocalTime>> takenByStaff = new HashMap<>();
        if (!walkIn) {
            List<Long> staffIds = candidates.stream()
                    .map(c -> bookableByUser.get(c.userId()))
                    .filter(java.util.Objects::nonNull)
                    .map(BookingDoctorInfo::staffId)
                    .toList();
            if (!staffIds.isEmpty()) {
                OffsetDateTime from = today.atStartOfDay(CLINIC_ZONE).toOffsetDateTime();
                OffsetDateTime to = today.plusDays(1).atStartOfDay(CLINIC_ZONE).toOffsetDateTime();
                for (DoctorTakenSlotView t : appointments.findTakenStartAtForDoctors(staffIds, from, to)) {
                    takenByStaff.computeIfAbsent(t.getDoctorId(), k -> new HashSet<>())
                            .add(t.getStartAt().atZoneSameInstant(CLINIC_ZONE).toLocalTime().truncatedTo(ChronoUnit.MINUTES));
                }
            }
        }

        LocalTime nowTime = LocalTime.now(clock);
        List<TransferDoctorOption> options = new ArrayList<>();
        for (ShiftDoctorLoad load : candidates) {
            if (walkIn) {
                options.add(new TransferDoctorOption(load, List.of()));
                continue;
            }
            BookingDoctorInfo info = bookableByUser.get(load.userId());
            if (info == null) {
                continue;
            }
            ClinicShift cs = savedShiftsByStaff.getOrDefault(info.staffId(),
                    WorkScheduleService.plannedClinicShift(ws, info.roomId(), info.slotMinutes()));
            Set<LocalTime> taken = takenByStaff.getOrDefault(info.staffId(), Set.of());
            List<Slot> available = new ArrayList<>();
            for (LocalTime t : grid(cs)) {
                if (t.plusMinutes(cs.slotMinutes()).isAfter(nowTime) && !taken.contains(t)) {
                    available.add(new Slot(t, true));
                }
            }
            options.add(new TransferDoctorOption(load, available));
        }
        return new TransferOptionsResponse(a.getId(), a.getChannel().name(), ws.id(), ws.name(), options);
    }

    /** Chuyển bệnh nhân sang bác sĩ/phòng khác cùng buổi hôm nay (D3 AC-09, AC-10). */
    public DoctorQueueItem transferDoctor(Long doctorUserId, Long appointmentId, DoctorTransferRequest req) {
        DoctorStaffInfo currentDoc = catalog.requireDoctorStaff(doctorUserId);
        Appointment a = lockOwnedToday(currentDoc.staffId(), appointmentId);
        if (a.getStatus() != Appointment.Status.CHECKED_IN && a.getStatus() != Appointment.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_TRANSFERRABLE",
                    "Chỉ chuyển phòng cho bệnh nhân đang chờ khám hoặc đang khám");
        }
        if (appointments.hasLockedClinicalDocuments(a.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "VISIT_HAS_SIGNED_DOCUMENT",
                    "Lượt khám đã ký đơn thuốc hoặc bệnh án, không thể chuyển phòng");
        }
        LocalDate today = LocalDate.now(clock);
        LocalTime nowTime = LocalTime.now(clock);
        WorkShiftResponse ws = schedule.activeShift(a.getWorkShiftId());
        if (!ws.endTime().isAfter(nowTime)) {
            throw ApiException.badRequest("SHIFT_ENDED", "Buổi khám này của hôm nay đã kết thúc");
        }
        BookingDoctorInfo target = catalog.bookingDoctor(req.doctorUserId());
        if (!schedule.isAssigned(today, a.getWorkShiftId(), req.doctorUserId())) {
            throw ApiException.badRequest("NOT_ON_SHIFT", "Bác sĩ đích không trực buổi này");
        }
        if (schedule.isDoctorUnavailable(today, a.getWorkShiftId(), target.staffId())) {
            throw new ApiException(HttpStatus.CONFLICT, "DOCTOR_UNAVAILABLE_ON_SHIFT",
                    "Bác sĩ đích đang báo bận đột xuất ở buổi khám này");
        }
        if (target.staffId().equals(currentDoc.staffId())) {
            throw ApiException.badRequest("SAME_DOCTOR", "Bệnh nhân đang thuộc phòng khám của bạn");
        }

        ClinicShift targetShift = schedule.lockOrCreateClinicShift(target.staffId(), today, ws,
                target.roomId(), target.slotMinutes());

        if (a.getChannel() != Appointment.Channel.WALK_IN) {
            if (appointments.countScheduledInShift(targetShift.id()) >= targetShift.maxPatients()) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "Ca khám của bác sĩ đích đã kín chỗ hẹn");
            }
            List<Slot> allSlots = appointmentService.slots(today, a.getWorkShiftId(), req.doctorUserId(), true).slots();
            LocalTime picked = req.startTime() != null ? req.startTime().truncatedTo(ChronoUnit.MINUTES)
                    : allSlots.stream()
                    .filter(Slot::available)
                    .map(Slot::time)
                    .findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL",
                            "Ca khám của bác sĩ đích không còn giờ trống"));

            boolean valid = allSlots.stream().anyMatch(s -> s.time().equals(picked) && s.available());
            if (!valid) {
                throw ApiException.badRequest("SLOT_INVALID", "Giờ khám không hợp lệ hoặc đã có người đặt");
            }
            a.setStartAt(today.atTime(picked).atZone(CLINIC_ZONE).toOffsetDateTime());
        } else {
            a.setStartAt(OffsetDateTime.now(clock));
        }

        Long oldDoctorId = a.getDoctorId();
        short nextQueue = (short) (appointments.maxQueueNumber(targetShift.id()) + 1);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setStartedAt(null);
        a.setCallCount((short) 0);
        a.setLastCalledAt(null);
        a.setShiftId(targetShift.id());
        a.setDoctorId(target.staffId());
        a.setSpecialtyId(target.specialtyId());
        a.setQueueNumber(nextQueue);
        a.setDesignated(false);
        a.setDesignationFee(BigDecimal.ZERO);

        try {
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            String msg = String.valueOf(e.getMostSpecificCause().getMessage());
            if (msg.contains("uq_appointment_doctor_slot")) {
                throw new ApiException(HttpStatus.CONFLICT, "SLOT_TAKEN", "Giờ này vừa có người đặt, vui lòng chọn giờ khác");
            }
            throw e;
        }
        audit.log(doctorUserId, "APPOINTMENT_TRANSFER", "appointment", a.getId(), Map.of(
                "fromDoctorId", oldDoctorId,
                "toDoctorId", target.staffId(),
                "reason", req.reason().trim()));
        appointmentService.notifyDoctorTransferred(a, doctorUserId);
        publishAfterCommit(a.getId());
        return itemById(target.staffId(), today, a.getId());
    }

    // ---------- Service API nội bộ cho emr / pharmacy ----------

    @Transactional(readOnly = true)
    public DoctorVisitContext requireVisitContext(Long appointmentId) {
        return visitContextsByIds(List.of(appointmentId)).values().stream()
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lượt khám không tồn tại"));
    }

    @Transactional(readOnly = true)
    public Map<Long, DoctorVisitContext> visitContextsByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, DoctorVisitContext> out = new LinkedHashMap<>();
        for (VisitContextView v : appointments.findVisitContexts(ids)) {
            out.put(v.getAppointmentId(), new DoctorVisitContext(
                    v.getAppointmentId(), v.getBookingCode(), v.getPatientId(), v.getDoctorStaffId(),
                    v.getDoctorUserId(), v.getDoctorName(), LocalDate.parse(v.getVisitDate()),
                    v.getWorkShiftId(), v.getWorkShiftName(), v.getSpecialtyId(), v.getSpecialtyName(),
                    v.getRoomName(), v.getQueueNumber(), v.getStatus(), v.getSymptoms(),
                    clinicTime(v.getStartedAt()), clinicTime(v.getFinishedAt())));
        }
        return out;
    }

    /**
     * Khóa dòng Appointment (PESSIMISTIC_WRITE) và xác thực đang IN_PROGRESS thuộc bác sĩ để chặn đua tạo 1-1
     * (medical_record / prescription) hoặc đóng ca đồng thời. Cho phép cả ca IN_PROGRESS tồn đọng từ ngày cũ để đóng ca.
     */
    public DoctorVisitContext lockOwnedInProgress(Long doctorStaffId, Long appointmentId) {
        Appointment a = lockOwned(doctorStaffId, appointmentId);
        if (a.getStatus() != Appointment.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "VISIT_NOT_IN_PROGRESS",
                    "Chỉ thao tác được khi lượt khám đang ở trạng thái Đang khám");
        }
        return requireVisitContext(appointmentId);
    }

    @Transactional(readOnly = true)
    public boolean hasInProgressVisitWithPatient(Long doctorStaffId, Long patientId) {
        return appointments.existsByDoctorIdAndPatientIdAndStatus(
                doctorStaffId, patientId, Appointment.Status.IN_PROGRESS);
    }

    @Transactional(readOnly = true)
    public List<Long> doneAppointmentIdsForPatient(Long patientId) {
        return appointments.findDoneIdsByPatientIdOrderByVisitDateDescIdDesc(patientId);
    }

    public void completeVisitByDoctor(Long appointmentId, Long doctorStaffId) {
        Appointment a = lockOwned(doctorStaffId, appointmentId);
        if (a.getStatus() != Appointment.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "VISIT_NOT_IN_PROGRESS",
                    "Chỉ hoàn tất được lượt khám đang ở trạng thái Đang khám");
        }
        a.setStatus(Appointment.Status.DONE);
        a.setFinishedAt(OffsetDateTime.now(clock));
        appointments.saveAndFlush(a);
        publishAfterCommit(a.getId());
    }

    // ---------- Nội bộ ----------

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

    private void ensureNotBusy(Long doctorStaffId) {
        if (appointments.existsByDoctorIdAndStatus(doctorStaffId, Appointment.Status.IN_PROGRESS)) {
            throw new ApiException(HttpStatus.CONFLICT, "DOCTOR_BUSY",
                    "Bạn đang có một bệnh nhân đang khám, vui lòng hoàn tất hoặc chuyển trạng thái trước khi gọi ca tiếp theo");
        }
    }

    private DoctorQueueItem startExamination(DoctorStaffInfo doc, Long appointmentId) {
        Appointment a = lockOwnedToday(doc.staffId(), appointmentId);
        if (a.getStatus() != Appointment.Status.CHECKED_IN) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CALLABLE",
                    "Chỉ gọi vào khám được bệnh nhân đang ở trạng thái Đã check-in");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        a.setStatus(Appointment.Status.IN_PROGRESS);
        if (a.getStartedAt() == null) {
            a.setStartedAt(now);
        }
        a.setCallCount((short) (a.getCallCount() + 1));
        a.setLastCalledAt(now);
        try {
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            String msg = String.valueOf(e.getMostSpecificCause().getMessage());
            if (msg.contains("uq_appointment_doctor_in_progress")) {
                throw new ApiException(HttpStatus.CONFLICT, "DOCTOR_BUSY",
                        "Bạn đang có một bệnh nhân đang khám, vui lòng hoàn tất trước khi gọi ca mới");
            }
            throw e;
        }
        publishAfterCommit(a.getId());
        return itemById(doc.staffId(), a.getVisitDate(), a.getId());
    }

    private Appointment lockOwned(Long doctorStaffId, Long appointmentId) {
        Appointment a = appointments.lockById(appointmentId)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lượt khám không tồn tại"));
        if (!doctorStaffId.equals(a.getDoctorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN_APPOINTMENT",
                    "Bạn không phải bác sĩ phụ trách lượt khám này");
        }
        return a;
    }

    private Appointment lockOwnedToday(Long doctorStaffId, Long appointmentId) {
        Appointment a = lockOwned(doctorStaffId, appointmentId);
        if (!LocalDate.now(clock).equals(a.getVisitDate())) {
            throw ApiException.badRequest("NOT_TODAY", "Chỉ thao tác được trên lượt khám của ngày hôm nay");
        }
        return a;
    }

    private DoctorQueueItem itemById(Long doctorStaffId, LocalDate date, Long appointmentId) {
        return appointments.findDoctorQueueRows(date, doctorStaffId, 0L).stream()
                .filter(r -> appointmentId.equals(r.getAppointmentId()))
                .findFirst()
                .map(DoctorQueueService::toItem)
                .orElseThrow(() -> ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lượt khám không tồn tại"));
    }

    private void publishAfterCommit(Long appointmentId) {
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

    private static DoctorQueueItem toItem(DoctorQueueRowView r) {
        LocalDate visitDate = r.getVisitDate() == null ? null : LocalDate.parse(r.getVisitDate());
        return new DoctorQueueItem(
                r.getAppointmentId(), r.getBookingCode(), visitDate, r.getQueueNumber(),
                r.getPatientId(), r.getPatientCode(), r.getPatientName(), r.getPhone(), r.getAllergyNote(),
                r.getChannel(), Boolean.TRUE.equals(r.getDesignated()),
                clinicTime(r.getStartAt()), clinicTime(r.getCheckedInAt()),
                clinicTime(r.getStartedAt()), clinicTime(r.getFinishedAt()),
                r.getCallCount() == null ? 0 : r.getCallCount(),
                clinicTime(r.getLastCalledAt()), r.getStatus(), r.getSymptoms(),
                r.getWorkShiftId(), r.getWorkShiftName(), r.getRoomName(),
                r.getSpecialtyId(), r.getSpecialtyName(), Boolean.TRUE.equals(r.getHasSignedRecord()));
    }

    private static OffsetDateTime clinicTime(Instant instant) {
        return instant == null ? null : instant.atZone(CLINIC_ZONE).toOffsetDateTime();
    }
}
