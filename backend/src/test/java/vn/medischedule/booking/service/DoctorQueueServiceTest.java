package vn.medischedule.booking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.AppointmentDtos.Slot;
import vn.medischedule.booking.dto.AppointmentDtos.SlotGrid;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorQueueItem;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorTransferRequest;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.DoctorQueueRowView;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DoctorQueueServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Clock FIXED_CLOCK = Clock.fixed(TODAY.atTime(9, 0).atZone(ZONE).toInstant(), ZONE);

    private AppointmentRepository appointments;
    private AppointmentService appointmentService;
    private WorkScheduleService schedule;
    private ClinicCatalogService catalog;
    private AuditLogService audit;
    private QueueEventHub hub;
    private DoctorQueueService service;

    @BeforeEach
    void setUp() {
        appointments = mock(AppointmentRepository.class);
        appointmentService = mock(AppointmentService.class);
        schedule = mock(WorkScheduleService.class);
        catalog = mock(ClinicCatalogService.class);
        audit = mock(AuditLogService.class);
        hub = mock(QueueEventHub.class);
        service = new DoctorQueueService(appointments, appointmentService, schedule, catalog, audit, hub);
        service.clock = FIXED_CLOCK;

        when(catalog.requireDoctorStaff(10L)).thenReturn(
                new DoctorStaffInfo(100L, 10L, "BS. An", 1L, "Nội tổng quát", "ThS", "CCHN-01"));
    }

    @Test
    void callNext_transitionsCheckedInToInProgressAndBroadcasts() {
        Appointment a = appt(50L, 100L, Appointment.Status.CHECKED_IN, (short) 0);
        when(appointments.existsByDoctorIdAndStatus(100L, Appointment.Status.IN_PROGRESS)).thenReturn(false);
        when(appointments.findFirstByDoctorIdAndVisitDateAndStatusOrderByQueueNumberAscIdAsc(
                100L, TODAY, Appointment.Status.CHECKED_IN)).thenReturn(Optional.of(a));
        when(appointments.lockById(50L)).thenReturn(Optional.of(a));
        when(appointments.saveAndFlush(a)).thenReturn(a);
        DoctorQueueRowView row = mockQueueRow(50L, "IN_PROGRESS", (short) 1);
        when(appointments.findDoctorQueueRows(TODAY, 100L, 0L)).thenReturn(List.of(row));

        DoctorQueueItem result = service.callNext(10L, null);

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.IN_PROGRESS);
        assertThat(a.getCallCount()).isEqualTo((short) 1);
        assertThat(a.getStartedAt()).isNotNull();
        assertThat(result.status()).isEqualTo("IN_PROGRESS");
        verify(hub).broadcastRefresh(50L);
    }

    @Test
    void callNext_rejectsWhenDoctorAlreadyInProgress() {
        when(appointments.existsByDoctorIdAndStatus(100L, Appointment.Status.IN_PROGRESS)).thenReturn(true);

        assertThatThrownBy(() -> service.callNext(10L, null))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("DOCTOR_BUSY");
    }

    @Test
    void markNoShow_rejectsWhenCallCountLessThanThreeTodayOrHasSignedDocument() {
        Appointment a = appt(50L, 100L, Appointment.Status.CHECKED_IN, (short) 2);
        when(appointments.lockById(50L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.markNoShow(10L, 50L))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("CALL_COUNT_INSUFFICIENT");

        a.setCallCount((short) 3);
        when(appointments.hasLockedClinicalDocuments(50L)).thenReturn(true);
        assertThatThrownBy(() -> service.markNoShow(10L, 50L))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("VISIT_HAS_SIGNED_DOCUMENT");
    }

    @Test
    void markNoShow_closesStalePastInProgressEvenWithSingleCall() {
        LocalDate yesterday = TODAY.minusDays(1);
        Appointment a = appt(50L, 100L, Appointment.Status.IN_PROGRESS, (short) 1);
        a.setVisitDate(yesterday);
        a.setStartedAt(yesterday.atTime(16, 0).atZone(ZONE).toOffsetDateTime());
        when(appointments.lockById(50L)).thenReturn(Optional.of(a));
        when(appointments.hasLockedClinicalDocuments(50L)).thenReturn(false);
        when(appointments.saveAndFlush(a)).thenReturn(a);
        DoctorQueueRowView row = mockQueueRow(50L, "NO_SHOW", (short) 1);
        when(appointments.findDoctorQueueRows(yesterday, 100L, 0L)).thenReturn(List.of(row));

        DoctorQueueItem res = service.markNoShow(10L, 50L);

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.NO_SHOW);
        assertThat(a.getStartedAt()).isNull();
        assertThat(res.status()).isEqualTo("NO_SHOW");
    }

    @Test
    void transferDoctor_clearsDesignatedAndBlocksWhenSignedRxExists() {
        Appointment a = appt(50L, 100L, Appointment.Status.IN_PROGRESS, (short) 2);
        a.setWorkShiftId(1L);
        a.setChannel(Appointment.Channel.WEB);
        a.setDesignated(true);
        a.setDesignationFee(BigDecimal.valueOf(100_000));
        when(appointments.lockById(50L)).thenReturn(Optional.of(a));

        when(appointments.hasLockedClinicalDocuments(50L)).thenReturn(true);
        assertThatThrownBy(() -> service.transferDoctor(10L, 50L,
                new DoctorTransferRequest(20L, null, "Chuyển khoa")))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("VISIT_HAS_SIGNED_DOCUMENT");

        when(appointments.hasLockedClinicalDocuments(50L)).thenReturn(false);
        WorkShiftResponse ws = new WorkShiftResponse(1L, "Ca sáng", LocalTime.of(7, 30), LocalTime.of(12, 0), "#0e7490", true);
        when(schedule.activeShift(1L)).thenReturn(ws);
        BookingDoctorInfo target = new BookingDoctorInfo(200L, 20L, "BS. Bình", 2L, "Tim mạch", 15, 5L, "P.201");
        when(catalog.bookingDoctor(20L)).thenReturn(target);
        when(schedule.isAssigned(TODAY, 1L, 20L)).thenReturn(true);
        ClinicShift targetShift = new ClinicShift(300L, 5L, LocalTime.of(7, 30), LocalTime.of(12, 0), 15, 16);
        when(schedule.lockOrCreateClinicShift(200L, TODAY, ws, 5L, 15)).thenReturn(targetShift);
        when(appointments.countScheduledInShift(300L)).thenReturn(2L);
        when(appointmentService.slots(TODAY, 1L, 20L, true)).thenReturn(
                new SlotGrid("BS. Bình", "Tim mạch", "P.201", 15, List.of(new Slot(LocalTime.of(9, 15), true))));
        when(appointments.maxQueueNumber(300L)).thenReturn(4);
        when(appointments.saveAndFlush(a)).thenReturn(a);
        DoctorQueueRowView row = mockQueueRow(50L, "CHECKED_IN", (short) 0);
        when(appointments.findDoctorQueueRows(TODAY, 200L, 0L)).thenReturn(List.of(row));

        DoctorQueueItem res = service.transferDoctor(10L, 50L, new DoctorTransferRequest(20L, null, "Cần khám chuyên khoa Tim mạch"));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CHECKED_IN);
        assertThat(a.isDesignated()).isFalse();
        assertThat(a.getDesignationFee()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(a.getDoctorId()).isEqualTo(200L);
        assertThat(a.getCallCount()).isEqualTo((short) 0);
        assertThat(a.getQueueNumber()).isEqualTo((short) 5);
        assertThat(res.status()).isEqualTo("CHECKED_IN");
        verify(audit).log(eq(10L), eq("APPOINTMENT_TRANSFER"), eq("appointment"), eq(50L), any());
    }

    private static Appointment appt(Long id, Long doctorStaffId, Appointment.Status status, short calls) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setDoctorId(doctorStaffId);
        a.setVisitDate(TODAY);
        a.setStatus(status);
        a.setCallCount(calls);
        a.setQueueNumber((short) 1);
        a.setChannel(Appointment.Channel.GUEST);
        return a;
    }

    private static DoctorQueueRowView mockQueueRow(Long id, String status, short calls) {
        DoctorQueueRowView v = mock(DoctorQueueRowView.class);
        when(v.getAppointmentId()).thenReturn(id);
        when(v.getBookingCode()).thenReturn("BK000001");
        when(v.getVisitDate()).thenReturn(TODAY.toString());
        when(v.getQueueNumber()).thenReturn((short) 1);
        when(v.getPatientId()).thenReturn(1L);
        when(v.getPatientCode()).thenReturn("BN000001");
        when(v.getPatientName()).thenReturn("Nguyễn Văn A");
        when(v.getStatus()).thenReturn(status);
        when(v.getCallCount()).thenReturn(calls);
        when(v.getChannel()).thenReturn("GUEST");
        when(v.getWorkShiftId()).thenReturn(1L);
        when(v.getWorkShiftName()).thenReturn("Ca sáng");
        when(v.getRoomName()).thenReturn("P.101");
        when(v.getSpecialtyId()).thenReturn(1L);
        when(v.getSpecialtyName()).thenReturn("Nội tổng quát");
        when(v.getHasSignedRecord()).thenReturn(false);
        return v;
    }
}
