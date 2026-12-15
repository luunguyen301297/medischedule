package vn.medischedule.schedule.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.schedule.domain.ShiftRequest;
import vn.medischedule.schedule.domain.WorkAssignment;
import vn.medischedule.schedule.domain.WorkShift;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.AdminShiftDecisionRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.CreateSwapRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.CreateUnavailableRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.HandleUnavailableRequest;
import vn.medischedule.schedule.repository.ShiftRepository;
import vn.medischedule.schedule.repository.ShiftRequestRepository;
import vn.medischedule.schedule.repository.WorkAssignmentRepository;
import vn.medischedule.schedule.repository.WorkShiftRepository;
import vn.medischedule.system.service.AuditLogService;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit test cho đổi ca SWAP (A3 duyệt đổi work_assignment) và báo bận đột xuất UNAVAILABLE (Lễ tân R3). */
class DoctorScheduleServiceTest {

    WorkShiftRepository workShifts = mock(WorkShiftRepository.class);
    WorkAssignmentRepository assignments = mock(WorkAssignmentRepository.class);
    ShiftRepository clinicShifts = mock(ShiftRepository.class);
    ShiftRequestRepository shiftRequests = mock(ShiftRequestRepository.class);
    ClinicCatalogService catalog = mock(ClinicCatalogService.class);
    AuthService auth = mock(AuthService.class);
    AuditLogService audit = mock(AuditLogService.class);
    ShiftAppointmentStatsProvider stats = mock(ShiftAppointmentStatsProvider.class);

    DoctorScheduleService service = new DoctorScheduleService(
            workShifts, assignments, clinicShifts, shiftRequests, catalog, auth, audit, List.of(stats));

    LocalDate tomorrow = LocalDate.now(DoctorScheduleService.CLINIC_ZONE).plusDays(1);
    WorkShift morning = ws(1L, "Sáng", "07:00", "11:30");
    WorkShift afternoon = ws(2L, "Chiều", "13:00", "17:00");
    DoctorStaffInfo docA = new DoctorStaffInfo(101L, 10L, "BS. An", 1L, "Nội tổng quát", "BS.CKI", "CCHN-01");
    DoctorStaffInfo docB = new DoctorStaffInfo(102L, 20L, "BS. Bình", 1L, "Nội tổng quát", "ThS", "CCHN-02");

    @BeforeEach
    void setUp() {
        when(workShifts.findById(1L)).thenReturn(Optional.of(morning));
        when(workShifts.findById(2L)).thenReturn(Optional.of(afternoon));
        when(workShifts.findAllById(any())).thenReturn(List.of(morning, afternoon));
        when(catalog.requireDoctorStaff(10L)).thenReturn(docA);
        when(catalog.findDoctorStaff(10L)).thenReturn(Optional.of(docA));
        when(catalog.findDoctorStaff(20L)).thenReturn(Optional.of(docB));
        when(catalog.listDoctorStaffByIds(any())).thenAnswer(inv -> {
            java.util.Collection<Long> ids = inv.getArgument(0);
            return List.of(docA, docB).stream().filter(d -> ids.contains(d.staffId())).toList();
        });
        when(auth.briefs(any())).thenReturn(Map.of());
        when(shiftRequests.saveAndFlush(any())).thenAnswer(i -> {
            ShiftRequest r = i.getArgument(0);
            if (r.getId() == null) r.setId(500L);
            return r;
        });
    }

    @Test
    void peerSwapApprovedAutomaticallySwapsWorkAssignments() {
        WorkAssignment assignA = assignment(1L, tomorrow, morning, 10L);
        WorkAssignment assignB = assignment(2L, tomorrow, afternoon, 20L);

        when(assignments.existsByWorkDateAndWorkShiftIdAndUserId(tomorrow, 1L, 10L)).thenReturn(true);
        when(assignments.existsByWorkDateAndWorkShiftIdAndUserId(tomorrow, 2L, 20L)).thenReturn(true);
        when(assignments.findByWorkDateAndUserIdIn(tomorrow, List.of(10L))).thenReturn(List.of(assignA));
        when(assignments.findByWorkDateAndUserIdIn(tomorrow, List.of(20L))).thenReturn(List.of(assignB));
        when(assignments.findByWorkDateAndWorkShiftIdAndUserId(tomorrow, 1L, 10L)).thenReturn(Optional.of(assignA));
        when(assignments.findByWorkDateAndWorkShiftIdAndUserId(tomorrow, 2L, 20L)).thenReturn(Optional.of(assignB));

        var created = service.createSwapRequest(10L,
                new CreateSwapRequest(tomorrow, 1L, tomorrow, 2L, 20L, "Đổi ca trực hội chẩn"));
        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(created.targetDoctorUserId()).isEqualTo(20L);

        ShiftRequest saved = new ShiftRequest();
        saved.setId(500L);
        saved.setDoctorId(101L);
        saved.setWorkDate(tomorrow);
        saved.setWorkShiftId(1L);
        saved.setTargetWorkDate(tomorrow);
        saved.setTargetWorkShiftId(2L);
        saved.setTargetDoctorId(102L);
        saved.setType(ShiftRequest.Type.SWAP);
        saved.setReason("Đổi ca trực hội chẩn");
        saved.setStatus(ShiftRequest.Status.PENDING);
        when(shiftRequests.lockById(500L)).thenReturn(Optional.of(saved));

        var approved = service.approveSwap(1L, 500L, new AdminShiftDecisionRequest("Đồng ý đổi ca"));
        assertThat(approved.status()).isEqualTo("APPROVED");
        verify(assignments).delete(assignA);
        verify(assignments).delete(assignB);
    }

    @Test
    void unavailableAlertBlocksHandleUntilAppointmentsCoordinatedOrForcedWithNote() {
        WorkAssignment assignA = assignment(1L, tomorrow, morning, 10L);
        when(assignments.existsByWorkDateAndWorkShiftIdAndUserId(tomorrow, 1L, 10L)).thenReturn(true);
        when(assignments.findByWorkDateAndWorkShiftIdAndUserId(tomorrow, 1L, 10L)).thenReturn(Optional.of(assignA));

        var alert = service.createUnavailableRequest(10L,
                new CreateUnavailableRequest(tomorrow, 1L, "Đi công tác đột xuất Sở Y tế"));
        assertThat(alert.type()).isEqualTo("UNAVAILABLE");
        assertThat(alert.status()).isEqualTo("PENDING");

        ShiftRequest saved = new ShiftRequest();
        saved.setId(500L);
        saved.setDoctorId(101L);
        saved.setWorkDate(tomorrow);
        saved.setWorkShiftId(1L);
        saved.setType(ShiftRequest.Type.UNAVAILABLE);
        saved.setReason("Đi công tác đột xuất Sở Y tế");
        saved.setStatus(ShiftRequest.Status.PENDING);
        when(shiftRequests.lockById(500L)).thenReturn(Optional.of(saved));

        // Vẫn còn 2 bệnh nhân chưa chuyển bác sĩ -> chặn nếu không force + note (AC-16)
        when(stats.countActiveInShift(101L, tomorrow, 1L)).thenReturn(2);
        assertThatThrownBy(() -> service.markUnavailableHandled(2L, 500L, new HandleUnavailableRequest(false, null)))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("UNHANDLED_APPOINTMENTS_REMAIN");
        verify(assignments, never()).delete(any());

        // Sau khi Lễ tân điều phối hết về 0 lịch hẹn -> hoàn tất HANDLED và gỡ phân ca bác sĩ (AC-15)
        when(stats.countActiveInShift(101L, tomorrow, 1L)).thenReturn(0);
        var handled = service.markUnavailableHandled(2L, 500L, new HandleUnavailableRequest(false, "Đã chuyển 2 BN sang BS Bình"));
        assertThat(handled.status()).isEqualTo("HANDLED");
        verify(assignments).delete(assignA);
    }

    private static WorkShift ws(Long id, String name, String start, String end) {
        WorkShift s = new WorkShift();
        s.setId(id);
        s.setName(name);
        s.setStartTime(LocalTime.parse(start));
        s.setEndTime(LocalTime.parse(end));
        s.setColor("#0e7490");
        s.setActive(true);
        return s;
    }

    private static WorkAssignment assignment(Long id, LocalDate date, WorkShift s, Long userId) {
        WorkAssignment a = new WorkAssignment();
        a.setId(id);
        a.setWorkDate(date);
        a.setWorkShift(s);
        a.setUserId(userId);
        return a;
    }
}
