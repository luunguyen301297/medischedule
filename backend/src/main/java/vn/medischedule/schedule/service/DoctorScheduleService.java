package vn.medischedule.schedule.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.dto.AuthDtos.UserBrief;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorOption;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.schedule.domain.Shift;
import vn.medischedule.schedule.domain.ShiftRequest;
import vn.medischedule.schedule.domain.WorkAssignment;
import vn.medischedule.schedule.domain.WorkShift;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.AdminShiftDecisionRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.CreateSwapRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.CreateUnavailableRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.DoctorScheduleOverview;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.DoctorShiftAssignmentItem;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.HandleUnavailableRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.ShiftRequestItem;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.SwapCandidateDoctor;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.repository.ShiftRepository;
import vn.medischedule.schedule.repository.ShiftRequestRepository;
import vn.medischedule.schedule.repository.WorkAssignmentRepository;
import vn.medischedule.schedule.repository.WorkShiftRepository;
import vn.medischedule.system.service.AuditLogService;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lịch trực cá nhân của Bác sĩ, đăng ký đổi ca SWAP (A3 Admin duyệt tự động đổi work_assignment)
 * và báo bận đột xuất UNAVAILABLE (R3 Lễ tân điều phối bệnh nhân bị ảnh hưởng) — Use case D4.
 */
@Service
@Transactional
public class DoctorScheduleService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int MAX_RANGE_DAYS = 42;

    private final WorkShiftRepository workShifts;
    private final WorkAssignmentRepository assignments;
    private final ShiftRepository clinicShifts;
    private final ShiftRequestRepository shiftRequests;
    private final ClinicCatalogService catalog;
    private final AuthService auth;
    private final AuditLogService audit;
    private final List<ShiftAppointmentStatsProvider> statsProviders;

    Clock clock = Clock.system(CLINIC_ZONE);

    @Autowired
    public DoctorScheduleService(WorkShiftRepository workShifts,
                                 WorkAssignmentRepository assignments,
                                 ShiftRepository clinicShifts,
                                 ShiftRequestRepository shiftRequests,
                                 ClinicCatalogService catalog,
                                 AuthService auth,
                                 AuditLogService audit,
                                 @Autowired(required = false) List<ShiftAppointmentStatsProvider> statsProviders) {
        this.workShifts = workShifts;
        this.assignments = assignments;
        this.clinicShifts = clinicShifts;
        this.shiftRequests = shiftRequests;
        this.catalog = catalog;
        this.auth = auth;
        this.audit = audit;
        this.statsProviders = statsProviders == null ? List.of() : statsProviders;
    }

    // ---------- Phía Bác sĩ (D4) ----------

    @Transactional(readOnly = true)
    public DoctorScheduleOverview mySchedule(Long userId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw ApiException.badRequest("INVALID_RANGE", "Khoảng ngày không hợp lệ (tối đa " + MAX_RANGE_DAYS + " ngày)");
        }
        Optional<DoctorStaffInfo> docOpt = catalog.findDoctorStaff(userId);
        List<WorkShiftResponse> activeWs = workShifts.findAllByOrderByStartTimeAscNameAsc().stream()
                .filter(WorkShift::isActive).map(WorkShiftResponse::of).toList();
        if (docOpt.isEmpty()) {
            // ADMIN không có hồ sơ staff mở khu /doctor/schedule vẫn xem được khung trống an toàn
            return new DoctorScheduleOverview(null, userId, auth.get(userId).fullName(), null, null,
                    activeWs, List.of(), List.of());
        }
        DoctorStaffInfo doc = docOpt.get();
        String defaultRoom = catalog.firstActiveRoomNameOfSpecialty(doc.specialtyId()).orElse(null);
        Map<Long, String> roomNames = catalog.roomNamesById();
        Map<String, Integer> activeCounts = activeCounts(doc.staffId(), from, to);

        Map<Long, ShiftRequest> merged = new java.util.LinkedHashMap<>();
        for (ShiftRequest r : shiftRequests.findTop30ByDoctorIdOrderByCreatedAtDesc(doc.staffId())) merged.put(r.getId(), r);
        for (ShiftRequest r : shiftRequests.findByDoctorIdAndWorkDateBetweenOrderByCreatedAtDesc(doc.staffId(), from, to)) {
            merged.putIfAbsent(r.getId(), r);
        }
        List<ShiftRequest> allMyRequests = merged.values().stream()
                .sorted(Comparator.comparing(ShiftRequest::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        List<ShiftRequestItem> enrichedRequests = enrichRequests(allMyRequests);
        Map<String, ShiftRequestItem> latestBySlot = new HashMap<>();
        for (ShiftRequestItem item : enrichedRequests) {
            if (item.workShiftId() != null && !"CANCELLED".equals(item.status())) {
                latestBySlot.putIfAbsent(item.workDate() + ":" + item.workShiftId(), item);
            }
        }

        List<WorkAssignment> rawAssignments = assignments.findByUserIdAndWorkDateBetween(userId, from, to);
        Map<String, Shift> savedShifts = new HashMap<>();
        for (Shift s : clinicShifts.findByDoctorIdAndWorkDateBetween(doc.staffId(), from, to)) {
            if (s.getWorkShiftId() != null) savedShifts.put(s.getWorkDate() + ":" + s.getWorkShiftId(), s);
        }

        LocalDate today = LocalDate.now(clock);
        LocalTime nowTime = LocalTime.now(clock);

        List<DoctorShiftAssignmentItem> myAssignments = rawAssignments
                .stream()
                .sorted(Comparator.comparing(WorkAssignment::getWorkDate)
                        .thenComparing(a -> a.getWorkShift().getStartTime()))
                .map(a -> {
                    WorkShift ws = a.getWorkShift();
                    String key = a.getWorkDate() + ":" + ws.getId();
                    Shift saved = savedShifts.get(key);
                    String roomName = saved != null ? roomNames.getOrDefault(saved.getRoomId(), defaultRoom) : defaultRoom;
                    int count = activeCounts.getOrDefault(key, 0);
                    ShiftRequestItem latest = latestBySlot.get(key);
                    boolean notEnded = a.getWorkDate().isAfter(today)
                            || (a.getWorkDate().equals(today) && ws.getEndTime().isAfter(nowTime));
                    boolean modifiable = notEnded && (latest == null || !"PENDING".equals(latest.status()));
                    return new DoctorShiftAssignmentItem(
                            a.getId(), a.getWorkDate(), ws.getId(), ws.getName(), ws.getStartTime(), ws.getEndTime(),
                            ws.getColor(), roomName, doc.specialtyName(), count, modifiable, latest);
                })
                .toList();

        return new DoctorScheduleOverview(
                doc.staffId(), doc.userId(), doc.fullName(), doc.specialtyName(), defaultRoom,
                activeWs, myAssignments, enrichedRequests.stream().limit(40).toList());
    }

    /** Danh sách bác sĩ đang trực ở ca đích (trừ chính mình và người đang báo bận) để chọn hoán đổi ca (AC-11). */
    @Transactional(readOnly = true)
    public List<SwapCandidateDoctor> swapCandidates(Long userId, LocalDate targetDate, Long targetWorkShiftId) {
        Set<Long> assignedUsers = assignments.findByWorkDateAndWorkShiftId(targetDate, targetWorkShiftId).stream()
                .map(WorkAssignment::getUserId)
                .filter(id -> !id.equals(userId))
                .collect(Collectors.toSet());
        if (assignedUsers.isEmpty()) {
            return List.of();
        }
        Set<Long> unavailableStaffIds = new HashSet<>(shiftRequests.findUnavailableDoctorStaffIds(
                targetDate, targetWorkShiftId, List.of(ShiftRequest.Status.PENDING, ShiftRequest.Status.HANDLED)));

        return assignedUsers.stream()
                .map(catalog::findDoctorStaff)
                .flatMap(Optional::stream)
                .filter(d -> !unavailableStaffIds.contains(d.staffId()))
                .sorted(Comparator.comparing(DoctorStaffInfo::fullName))
                .map(d -> new SwapCandidateDoctor(d.userId(), d.staffId(), d.fullName(), d.specialtyName()))
                .toList();
    }

    /** Bác sĩ gửi yêu cầu đăng ký đổi ca SWAP (sang ca trống hoặc hoán đổi với bác sĩ khác — AC-11, AC-12). */
    public ShiftRequestItem createSwapRequest(Long userId, CreateSwapRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        WorkShift sourceWs = requireShift(req.sourceWorkShiftId());
        WorkShift targetWs = requireShift(req.targetWorkShiftId());
        if (!targetWs.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "WORK_SHIFT_INACTIVE", "Ca muốn đổi sang hiện đã ngừng hoạt động");
        }
        requireShiftNotEnded(req.sourceDate(), sourceWs, "Không thể xin đổi ca đã qua hoặc đã kết thúc");
        requireShiftNotEnded(req.targetDate(), targetWs, "Ca đích muốn đổi sang đã qua hoặc đã kết thúc");

        if (req.sourceDate().equals(req.targetDate()) && sourceWs.getId().equals(targetWs.getId())) {
            throw ApiException.badRequest("SAME_SHIFT", "Ca muốn đổi sang trùng với chính ca trực hiện tại");
        }
        if (!assignments.existsByWorkDateAndWorkShiftIdAndUserId(req.sourceDate(), sourceWs.getId(), userId)) {
            throw ApiException.badRequest("SOURCE_NOT_ASSIGNED", "Bạn không có lịch phân công trực ở buổi gốc đã chọn");
        }
        if (shiftRequests.existsByDoctorIdAndWorkDateAndWorkShiftIdAndStatus(
                doc.staffId(), req.sourceDate(), sourceWs.getId(), ShiftRequest.Status.PENDING)) {
            throw new ApiException(HttpStatus.CONFLICT, "SHIFT_REQUEST_EXISTS",
                    "Buổi trực này đã có một yêu cầu đổi ca / báo bận đang chờ xử lý");
        }

        // Kiểm tra bác sĩ gửi yêu cầu không bị trùng ca / chồng giờ tại ngày đích (bỏ qua chính ca gốc nếu cùng ngày)
        validateNoOverlapOnTarget(userId, doc.fullName(), req.targetDate(), targetWs,
                req.sourceDate().equals(req.targetDate()) ? sourceWs.getId() : null);

        Long targetDoctorStaffId = null;
        if (req.targetDoctorUserId() != null) {
            if (req.targetDoctorUserId().equals(userId)) {
                throw ApiException.badRequest("SAME_DOCTOR", "Không thể chọn hoán đổi ca với chính mình");
            }
            DoctorStaffInfo peer = catalog.findDoctorStaff(req.targetDoctorUserId())
                    .orElseThrow(() -> ApiException.badRequest("TARGET_DOCTOR_INVALID", "Bác sĩ muốn hoán đổi không hợp lệ"));
            if (!assignments.existsByWorkDateAndWorkShiftIdAndUserId(req.targetDate(), targetWs.getId(), peer.userId())) {
                throw new ApiException(HttpStatus.CONFLICT, "TARGET_DOCTOR_NOT_ON_SHIFT",
                        peer.fullName() + " không trực ở ca đích đã chọn");
            }
            if (shiftRequests.existsByDoctorIdAndWorkDateAndWorkShiftIdAndStatus(
                    peer.staffId(), req.targetDate(), targetWs.getId(), ShiftRequest.Status.PENDING)) {
                throw new ApiException(HttpStatus.CONFLICT, "TARGET_DOCTOR_HAS_PENDING_REQUEST",
                        peer.fullName() + " đang có yêu cầu đổi ca / báo bận chờ xử lý ở ca đích");
            }
            // Kiểm tra bác sĩ đối ứng khi chuyển về ca gốc không bị trùng giờ tại ngày gốc
            validateNoOverlapOnTarget(peer.userId(), peer.fullName(), req.sourceDate(), sourceWs,
                    req.sourceDate().equals(req.targetDate()) ? targetWs.getId() : null);
            targetDoctorStaffId = peer.staffId();
        }

        ShiftRequest sr = new ShiftRequest();
        sr.setDoctorId(doc.staffId());
        sr.setShift(clinicShifts.findByDoctorIdAndWorkDateAndWorkShiftId(doc.staffId(), req.sourceDate(), sourceWs.getId())
                .orElse(null));
        sr.setWorkDate(req.sourceDate());
        sr.setWorkShiftId(sourceWs.getId());
        sr.setTargetWorkDate(req.targetDate());
        sr.setTargetWorkShiftId(targetWs.getId());
        sr.setTargetDoctorId(targetDoctorStaffId);
        sr.setType(ShiftRequest.Type.SWAP);
        sr.setReason(req.reason().trim());
        sr.setStatus(ShiftRequest.Status.PENDING);
        sr = saveCatchingDuplicatePending(sr);

        audit.log(userId, "SHIFT_SWAP_REQUESTED", "shift_request", sr.getId(),
                Map.of("sourceDate", req.sourceDate().toString(), "targetDate", req.targetDate().toString()));
        return enrichRequests(List.of(sr)).get(0);
    }

    /** Bác sĩ gửi báo bận đột xuất UNAVAILABLE -> chuyển thẳng sang màn Lễ tân điều phối R3 (AC-14). */
    public ShiftRequestItem createUnavailableRequest(Long userId, CreateUnavailableRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        WorkShift ws = requireShift(req.workShiftId());
        requireShiftNotEnded(req.workDate(), ws, "Không thể báo bận cho ca đã qua hoặc đã kết thúc");

        if (!assignments.existsByWorkDateAndWorkShiftIdAndUserId(req.workDate(), ws.getId(), userId)) {
            throw ApiException.badRequest("SOURCE_NOT_ASSIGNED", "Bạn không có lịch phân công trực ở buổi này");
        }
        if (shiftRequests.existsByDoctorIdAndWorkDateAndWorkShiftIdAndStatus(
                doc.staffId(), req.workDate(), ws.getId(), ShiftRequest.Status.PENDING)) {
            throw new ApiException(HttpStatus.CONFLICT, "SHIFT_REQUEST_EXISTS",
                    "Buổi trực này đã có yêu cầu đang chờ xử lý");
        }

        ShiftRequest sr = new ShiftRequest();
        sr.setDoctorId(doc.staffId());
        sr.setShift(clinicShifts.findByDoctorIdAndWorkDateAndWorkShiftId(doc.staffId(), req.workDate(), ws.getId())
                .orElse(null));
        sr.setWorkDate(req.workDate());
        sr.setWorkShiftId(ws.getId());
        sr.setType(ShiftRequest.Type.UNAVAILABLE);
        sr.setReason(req.reason().trim());
        sr.setStatus(ShiftRequest.Status.PENDING);
        sr = saveCatchingDuplicatePending(sr);

        audit.log(userId, "DOCTOR_UNAVAILABLE_REPORTED", "shift_request", sr.getId(),
                Map.of("workDate", req.workDate().toString(), "workShiftId", ws.getId()));
        return enrichRequests(List.of(sr)).get(0);
    }

    /** Bác sĩ tự thu hồi yêu cầu đổi ca / báo bận khi còn ở trạng thái PENDING (AC-16). */
    public ShiftRequestItem cancelMyRequest(Long userId, Long requestId) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        ShiftRequest sr = shiftRequests.lockById(requestId)
                .orElseThrow(() -> ApiException.notFound("SHIFT_REQUEST_NOT_FOUND", "Yêu cầu không tồn tại"));
        if (!doc.staffId().equals(sr.getDoctorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền hủy yêu cầu của bác sĩ khác");
        }
        if (sr.getStatus() != ShiftRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_HANDLED",
                    "Yêu cầu này đã được xử lý, không thể thu hồi");
        }
        sr.setStatus(ShiftRequest.Status.CANCELLED);
        sr.setHandledBy(doc.staffId());
        sr.setHandledByUserId(userId);
        sr.setHandledAt(OffsetDateTime.now(clock));
        shiftRequests.flush();
        return enrichRequests(List.of(sr)).get(0);
    }

    // ---------- Phía Quản trị viên duyệt đổi ca SWAP (A3 — AC-13) ----------

    @Transactional(readOnly = true)
    public List<ShiftRequestItem> listForAdmin(String status, String type) {
        List<ShiftRequest> all = shiftRequests.findTop100ByOrderByCreatedAtDesc();
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        String tp = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        List<ShiftRequest> filtered = all.stream()
                .filter(r -> st.isEmpty() || r.getStatus().name().equals(st))
                .filter(r -> tp.isEmpty() || r.getType().name().equals(tp))
                .limit(100)
                .toList();
        return enrichRequests(filtered);
    }

    @Transactional(readOnly = true)
    public long pendingSwapCount() {
        return shiftRequests.countByTypeAndStatus(ShiftRequest.Type.SWAP, ShiftRequest.Status.PENDING);
    }

    /**
     * Admin duyệt yêu cầu đổi ca SWAP (AC-13, TL Action Item #2):
     * kiểm tra lại điều kiện phân ca & trùng giờ, xóa phân ca cũ + flush trước khi chèn phân ca mới.
     */
    public ShiftRequestItem approveSwap(Long adminUserId, Long requestId, AdminShiftDecisionRequest req) {
        ShiftRequest sr = shiftRequests.lockById(requestId)
                .orElseThrow(() -> ApiException.notFound("SHIFT_REQUEST_NOT_FOUND", "Yêu cầu đổi ca không tồn tại"));
        if (sr.getType() != ShiftRequest.Type.SWAP) {
            throw ApiException.badRequest("INVALID_REQUEST_TYPE", "Chỉ duyệt được yêu cầu loại Đổi ca (SWAP)");
        }
        if (sr.getStatus() != ShiftRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_HANDLED", "Yêu cầu này đã được xử lý trước đó");
        }

        DoctorStaffInfo requester = catalog.listDoctorStaffByIds(List.of(sr.getDoctorId())).stream().findFirst()
                .orElseThrow(() -> ApiException.badRequest("DOCTOR_INVALID", "Không tìm thấy hồ sơ bác sĩ gửi yêu cầu"));
        WorkShift sourceWs = requireShift(sr.getWorkShiftId());
        WorkShift targetWs = requireShift(sr.getTargetWorkShiftId());
        requireShiftNotEnded(sr.getWorkDate(), sourceWs, "Ca trực gốc đã qua hoặc đã kết thúc, không thể duyệt đổi ca");
        requireShiftNotEnded(sr.getTargetWorkDate(), targetWs, "Ca đích đã qua hoặc đã kết thúc, không thể duyệt đổi ca");

        WorkAssignment sourceAssign = assignments.findByWorkDateAndWorkShiftIdAndUserId(
                        sr.getWorkDate(), sourceWs.getId(), requester.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "SWAP_CONFLICT",
                        requester.fullName() + " không còn nằm trong ca gốc trên lịch làm việc"));

        boolean sameDay = sr.getWorkDate().equals(sr.getTargetWorkDate());
        validateNoOverlapOnTarget(requester.userId(), requester.fullName(), sr.getTargetWorkDate(), targetWs,
                sameDay ? sourceWs.getId() : null);

        DoctorStaffInfo peer = null;
        WorkAssignment peerAssign = null;
        if (sr.getTargetDoctorId() != null) {
            peer = catalog.listDoctorStaffByIds(List.of(sr.getTargetDoctorId())).stream().findFirst()
                    .orElseThrow(() -> ApiException.badRequest("TARGET_DOCTOR_INVALID", "Không tìm thấy bác sĩ đối ứng"));
            DoctorStaffInfo peerRef = peer;
            peerAssign = assignments.findByWorkDateAndWorkShiftIdAndUserId(
                            sr.getTargetWorkDate(), targetWs.getId(), peerRef.userId())
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "SWAP_CONFLICT",
                            peerRef.fullName() + " không còn trực ở ca đích để hoán đổi"));
            validateNoOverlapOnTarget(peerRef.userId(), peerRef.fullName(), sr.getWorkDate(), sourceWs,
                    sameDay ? targetWs.getId() : null);
        }

        // TL Action Item #2: xóa & flush trước khi lưu phân ca mới để không vướng uq_work_assignment
        assignments.delete(sourceAssign);
        if (peerAssign != null) {
            assignments.delete(peerAssign);
        }
        assignments.flush();

        WorkAssignment newRequesterAssign = new WorkAssignment();
        newRequesterAssign.setWorkDate(sr.getTargetWorkDate());
        newRequesterAssign.setWorkShift(targetWs);
        newRequesterAssign.setUserId(requester.userId());
        assignments.save(newRequesterAssign);

        if (peer != null) {
            WorkAssignment newPeerAssign = new WorkAssignment();
            newPeerAssign.setWorkDate(sr.getWorkDate());
            newPeerAssign.setWorkShift(sourceWs);
            newPeerAssign.setUserId(peer.userId());
            assignments.save(newPeerAssign);
        }
        assignments.flush();

        sr.setStatus(ShiftRequest.Status.APPROVED);
        sr.setHandledByUserId(adminUserId);
        sr.setHandledBy(catalog.findStaffIdByUserId(adminUserId).orElse(null));
        sr.setDecisionNote(blankToNull(req == null ? null : req.note()));
        sr.setHandledAt(OffsetDateTime.now(clock));
        shiftRequests.flush();

        audit.log(adminUserId, "SHIFT_SWAP_APPROVED", "shift_request", sr.getId(),
                Map.of("doctorStaffId", sr.getDoctorId()));
        return enrichRequests(List.of(sr)).get(0);
    }

    public ShiftRequestItem rejectSwap(Long adminUserId, Long requestId, AdminShiftDecisionRequest req) {
        ShiftRequest sr = shiftRequests.lockById(requestId)
                .orElseThrow(() -> ApiException.notFound("SHIFT_REQUEST_NOT_FOUND", "Yêu cầu đổi ca không tồn tại"));
        if (sr.getType() != ShiftRequest.Type.SWAP) {
            throw ApiException.badRequest("INVALID_REQUEST_TYPE", "Chỉ từ chối được yêu cầu loại Đổi ca (SWAP)");
        }
        if (sr.getStatus() != ShiftRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_HANDLED", "Yêu cầu này đã được xử lý trước đó");
        }
        String note = blankToNull(req == null ? null : req.note());
        if (note == null) {
            throw ApiException.badRequest("NOTE_REQUIRED", "Vui lòng nhập lý do từ chối yêu cầu đổi ca");
        }
        sr.setStatus(ShiftRequest.Status.REJECTED);
        sr.setHandledByUserId(adminUserId);
        sr.setHandledBy(catalog.findStaffIdByUserId(adminUserId).orElse(null));
        sr.setDecisionNote(note);
        sr.setHandledAt(OffsetDateTime.now(clock));
        shiftRequests.flush();

        audit.log(adminUserId, "SHIFT_SWAP_REJECTED", "shift_request", sr.getId(), Map.of("note", note));
        return enrichRequests(List.of(sr)).get(0);
    }

    // ---------- Phía Lễ tân điều phối báo bận đột xuất (R3 — AC-14, AC-15, AC-16) ----------

    @Transactional(readOnly = true)
    public long pendingUnavailableCount() {
        return shiftRequests.countByTypeAndStatus(ShiftRequest.Type.UNAVAILABLE, ShiftRequest.Status.PENDING);
    }

    @Transactional(readOnly = true)
    public List<ShiftRequestItem> listUnavailableAlerts(String status) {
        List<ShiftRequest> rows;
        if (status == null || status.isBlank()) {
            rows = shiftRequests.findByTypeOrderByCreatedAtDesc(ShiftRequest.Type.UNAVAILABLE);
        } else {
            ShiftRequest.Status st;
            try {
                st = ShiftRequest.Status.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("STATUS_INVALID", "Trạng thái báo bận không hợp lệ");
            }
            rows = shiftRequests.findByTypeAndStatusOrderByWorkDateAscCreatedAtAsc(ShiftRequest.Type.UNAVAILABLE, st);
        }
        return enrichRequests(rows);
    }

    @Transactional(readOnly = true)
    public ShiftRequestItem getUnavailableAlert(Long requestId) {
        ShiftRequest sr = shiftRequests.findById(requestId)
                .filter(r -> r.getType() == ShiftRequest.Type.UNAVAILABLE)
                .orElseThrow(() -> ApiException.notFound("SHIFT_REQUEST_NOT_FOUND", "Cảnh báo báo bận không tồn tại"));
        return enrichRequests(List.of(sr)).get(0);
    }

    /**
     * Lễ tân đánh dấu đã điều phối xong ca bác sĩ báo bận (AC-15, AC-16):
     *   - Nếu vẫn còn lịch hẹn đang hoạt động gắn với bác sĩ báo bận mà chưa force + ghi chú -> 409 UNHANDLED_APPOINTMENTS_REMAIN.
     *   - Hoàn tất -> status = HANDLED và gỡ work_assignment của bác sĩ ở buổi đó (nếu ngày >= hôm nay).
     */
    public ShiftRequestItem markUnavailableHandled(Long staffUserId, Long requestId, HandleUnavailableRequest req) {
        ShiftRequest sr = shiftRequests.lockById(requestId)
                .orElseThrow(() -> ApiException.notFound("SHIFT_REQUEST_NOT_FOUND", "Cảnh báo báo bận không tồn tại"));
        if (sr.getType() != ShiftRequest.Type.UNAVAILABLE) {
            throw ApiException.badRequest("INVALID_REQUEST_TYPE", "Yêu cầu này không phải báo bận đột xuất");
        }
        if (sr.getStatus() != ShiftRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUEST_ALREADY_HANDLED", "Ca báo bận này đã được xử lý trước đó");
        }

        int remaining = countActiveInShift(sr.getDoctorId(), sr.getWorkDate(), sr.getWorkShiftId());
        String note = blankToNull(req == null ? null : req.note());
        boolean force = req != null && req.force();
        if (remaining > 0 && (!force || note == null)) {
            throw new ApiException(HttpStatus.CONFLICT, "UNHANDLED_APPOINTMENTS_REMAIN",
                    "Vẫn còn %d lịch hẹn chưa chuyển bác sĩ hoặc hủy/dời lịch. Hãy điều phối hết hoặc tích xác nhận kèm ghi chú phương án xử lý."
                            .formatted(remaining));
        }

        // Gỡ phân ca trực của bác sĩ báo bận nếu buổi trực chưa qua ngày để đồng bộ lịch làm việc (AC-15)
        if (!sr.getWorkDate().isBefore(LocalDate.now(clock)) && sr.getWorkShiftId() != null) {
            catalog.listDoctorStaffByIds(List.of(sr.getDoctorId())).stream().findFirst().ifPresent(doc ->
                    assignments.findByWorkDateAndWorkShiftIdAndUserId(sr.getWorkDate(), sr.getWorkShiftId(), doc.userId())
                            .ifPresent(assignments::delete));
        }

        sr.setStatus(ShiftRequest.Status.HANDLED);
        sr.setHandledByUserId(staffUserId);
        sr.setHandledBy(catalog.findStaffIdByUserId(staffUserId).orElse(null));
        sr.setDecisionNote(note);
        sr.setHandledAt(OffsetDateTime.now(clock));
        shiftRequests.flush();

        audit.log(staffUserId, "DOCTOR_UNAVAILABLE_HANDLED", "shift_request", sr.getId(),
                Map.of("remainingAppointments", remaining));
        return enrichRequests(List.of(sr)).get(0);
    }

    // ---------- Tiện ích nội bộ ----------

    private void validateNoOverlapOnTarget(Long userId, String fullName, LocalDate date, WorkShift targetWs,
                                           Long ignoredWorkShiftId) {
        List<WorkAssignment> onDate = assignments.findByWorkDateAndUserIdIn(date, List.of(userId));
        for (WorkAssignment existing : onDate) {
            WorkShift ws = existing.getWorkShift();
            if (ignoredWorkShiftId != null && ws.getId().equals(ignoredWorkShiftId)) {
                continue;
            }
            if (ws.getId().equals(targetWs.getId())) {
                throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ASSIGNED_ON_TARGET",
                        fullName + " đã được phân trực ở ca " + targetWs.getName() + " ngày " + date);
            }
            if (ws.overlaps(targetWs)) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_OVERLAP",
                        fullName + " đã có ca " + ws.getName() + " trùng giờ trong ngày " + date);
            }
        }
    }

    private void requireShiftNotEnded(LocalDate date, WorkShift ws, String message) {
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today)) {
            throw ApiException.badRequest("PAST_OR_ENDED_SHIFT", message);
        }
        if (date.equals(today) && !ws.getEndTime().isAfter(LocalTime.now(clock))) {
            throw ApiException.badRequest("PAST_OR_ENDED_SHIFT", message);
        }
    }

    private WorkShift requireShift(Long id) {
        if (id == null) {
            throw ApiException.badRequest("WORK_SHIFT_NOT_FOUND", "Thiếu thông tin ca làm việc");
        }
        return workShifts.findById(id)
                .orElseThrow(() -> ApiException.notFound("WORK_SHIFT_NOT_FOUND", "Ca làm việc không tồn tại"));
    }

    private ShiftRequest saveCatchingDuplicatePending(ShiftRequest sr) {
        try {
            return shiftRequests.saveAndFlush(sr);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_shift_request_pending")) {
                throw new ApiException(HttpStatus.CONFLICT, "SHIFT_REQUEST_EXISTS",
                        "Buổi trực này đã có yêu cầu đang chờ xử lý");
            }
            throw e;
        }
    }

    private Map<String, Integer> activeCounts(Long doctorStaffId, LocalDate from, LocalDate to) {
        for (ShiftAppointmentStatsProvider p : statsProviders) {
            return p.activeCountsByShift(doctorStaffId, from, to);
        }
        return Map.of();
    }

    private int countActiveInShift(Long doctorStaffId, LocalDate date, Long workShiftId) {
        if (workShiftId == null) {
            return 0;
        }
        for (ShiftAppointmentStatsProvider p : statsProviders) {
            return p.countActiveInShift(doctorStaffId, date, workShiftId);
        }
        return 0;
    }

    private List<ShiftRequestItem> enrichRequests(List<ShiftRequest> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> staffIds = new HashSet<>();
        Set<Long> shiftIds = new HashSet<>();
        Set<Long> handlerUserIds = new HashSet<>();
        for (ShiftRequest r : list) {
            staffIds.add(r.getDoctorId());
            if (r.getTargetDoctorId() != null) staffIds.add(r.getTargetDoctorId());
            if (r.getWorkShiftId() != null) shiftIds.add(r.getWorkShiftId());
            if (r.getTargetWorkShiftId() != null) shiftIds.add(r.getTargetWorkShiftId());
            if (r.getHandledByUserId() != null) handlerUserIds.add(r.getHandledByUserId());
        }
        Map<Long, DoctorStaffInfo> staffMap = catalog.listDoctorStaffByIds(staffIds).stream()
                .collect(Collectors.toMap(DoctorStaffInfo::staffId, Function.identity()));
        Map<Long, WorkShift> wsMap = workShifts.findAllById(shiftIds).stream()
                .collect(Collectors.toMap(WorkShift::getId, Function.identity()));
        Map<Long, UserBrief> handlers = auth.briefs(handlerUserIds);
        Map<Long, String> roomBySpecialty = catalog.firstActiveRoomNamesBySpecialty();
        Map<String, Integer> affectedCounts = new HashMap<>();
        Map<Long, List<ShiftRequest>> byDoctor = list.stream().filter(r -> r.getWorkShiftId() != null)
                .collect(Collectors.groupingBy(ShiftRequest::getDoctorId));
        byDoctor.forEach((docId, reqs) -> {
            LocalDate min = reqs.stream().map(ShiftRequest::getWorkDate).min(LocalDate::compareTo).orElseThrow();
            LocalDate max = reqs.stream().map(ShiftRequest::getWorkDate).max(LocalDate::compareTo).orElseThrow();
            activeCounts(docId, min, max).forEach((k, v) -> affectedCounts.put(docId + "|" + k, v));
        });

        return list.stream().map(r -> {
            DoctorStaffInfo doc = staffMap.get(r.getDoctorId());
            DoctorStaffInfo targetDoc = r.getTargetDoctorId() == null ? null : staffMap.get(r.getTargetDoctorId());
            WorkShift ws = r.getWorkShiftId() == null ? null : wsMap.get(r.getWorkShiftId());
            WorkShift targetWs = r.getTargetWorkShiftId() == null ? null : wsMap.get(r.getTargetWorkShiftId());
            String roomName = doc == null || doc.specialtyId() == null ? null : roomBySpecialty.get(doc.specialtyId());
            UserBrief handler = r.getHandledByUserId() == null ? null : handlers.get(r.getHandledByUserId());
            int affected = affectedCounts.getOrDefault(
                    r.getDoctorId() + "|" + r.getWorkDate() + ":" + r.getWorkShiftId(), 0);
            return new ShiftRequestItem(
                    r.getId(),
                    r.getType().name(),
                    r.getStatus().name(),
                    r.getDoctorId(),
                    doc == null ? null : doc.userId(),
                    doc == null ? "(không rõ)" : doc.fullName(),
                    doc == null ? null : doc.specialtyName(),
                    roomName,
                    r.getWorkDate(),
                    r.getWorkShiftId(),
                    ws == null ? null : ws.getName(),
                    ws == null ? null : ws.getStartTime(),
                    ws == null ? null : ws.getEndTime(),
                    r.getTargetWorkDate(),
                    r.getTargetWorkShiftId(),
                    targetWs == null ? null : targetWs.getName(),
                    targetWs == null ? null : targetWs.getStartTime(),
                    targetWs == null ? null : targetWs.getEndTime(),
                    r.getTargetDoctorId(),
                    targetDoc == null ? null : targetDoc.userId(),
                    targetDoc == null ? null : targetDoc.fullName(),
                    r.getReason(),
                    r.getDecisionNote(),
                    handler == null ? null : handler.fullName(),
                    r.getHandledAt(),
                    r.getCreatedAt(),
                    affected);
        }).toList();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
