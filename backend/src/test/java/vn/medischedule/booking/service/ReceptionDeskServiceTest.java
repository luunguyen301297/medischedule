package vn.medischedule.booking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.domain.DoctorRequest;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.dto.AppointmentDtos.CancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.CheckInRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ReassignRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ReorderQueueAction;
import vn.medischedule.booking.dto.AppointmentDtos.ReorderQueueRequest;
import vn.medischedule.booking.dto.AppointmentDtos.StaffRescheduleRequest;
import vn.medischedule.booking.dto.AppointmentDtos.WalkInRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.RejectDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.ScheduleDoctorRequest;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.AppointmentRowView;
import vn.medischedule.booking.repository.AppointmentRepository.QueueRowView;
import vn.medischedule.booking.repository.DoctorRequestRepository;
import vn.medischedule.booking.repository.DoctorRequestRepository.StaffDoctorRequestView;
import vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.dto.PatientDtos.ReceptionPatientRequest;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.schedule.dto.ScheduleDtos.ClinicShift;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.WorkScheduleService;
import vn.medischedule.system.service.SystemSettingService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit test cho màn Lễ tân: check-in, walk-in, no-show, hủy sau check-in, hàng đợi, đổi bác sĩ, yêu cầu bác sĩ. */
class ReceptionDeskServiceTest {

    AppointmentRepository appointments = mock(AppointmentRepository.class);
    DoctorRequestRepository doctorRequests = mock(DoctorRequestRepository.class);
    WorkScheduleService schedule = mock(WorkScheduleService.class);
    ClinicCatalogService catalog = mock(ClinicCatalogService.class);
    PatientService patients = mock(PatientService.class);
    SystemSettingService settings = mock(SystemSettingService.class);
    AuthService auth = mock(AuthService.class);

    PriceListService prices = mock(PriceListService.class);
    NotificationService notifications = mock(NotificationService.class);
    QueueEventHub hub = mock(QueueEventHub.class);
    AppointmentService service = new AppointmentService(appointments, schedule, catalog, patients, settings, auth, prices, notifications, hub);

    {
        when(prices.designationFee(any())).thenReturn(BigDecimal.ZERO);
    }
    DoctorRequestService requestService = new DoctorRequestService(doctorRequests, catalog, schedule, auth, service);

    static final LocalDate TODAY = LocalDate.of(2026, 11, 28);
    static final String PHONE = "0912345678";

    WorkShiftResponse morning = new WorkShiftResponse(1L, "Sáng", LocalTime.of(7, 0), LocalTime.of(11, 30), "#0ea5e9", true);
    BookingDoctorInfo doctorA = new BookingDoctorInfo(50L, 100L, "BS A", 3L, "Nội tổng quát", 15, 13L, "P101");
    BookingDoctorInfo doctorB = new BookingDoctorInfo(51L, 101L, "BS B", 3L, "Nội tổng quát", 15, 14L, "P102");
    ClinicShift shiftA = new ClinicShift(900L, 13L, LocalTime.of(7, 0), LocalTime.of(11, 30), 15, 18);
    ClinicShift shiftB = new ClinicShift(901L, 14L, LocalTime.of(7, 0), LocalTime.of(11, 30), 15, 18);

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(ZonedDateTime.of(TODAY, LocalTime.of(11, 10), AppointmentService.CLINIC_ZONE).toInstant(),
                AppointmentService.CLINIC_ZONE);
        service.clock = fixed;
        requestService.clock = fixed;

        when(schedule.activeShift(1L)).thenReturn(morning);
        when(schedule.shiftInfo(1L)).thenReturn(morning);
        when(catalog.bookingDoctor(100L)).thenReturn(doctorA);
        when(catalog.bookingDoctor(101L)).thenReturn(doctorB);
        when(schedule.isAssigned(TODAY, 1L, 100L)).thenReturn(true);
        when(schedule.isAssigned(TODAY, 1L, 101L)).thenReturn(true);
        when(schedule.lockClinicShift(900L)).thenReturn(shiftA);
        when(schedule.lockOrCreateClinicShift(eq(50L), eq(TODAY), any(), anyLong(), anyInt())).thenReturn(shiftA);
        when(schedule.lockOrCreateClinicShift(eq(51L), eq(TODAY), any(), anyLong(), anyInt())).thenReturn(shiftB);
        when(settings.intValue(eq(AppointmentService.MAX_PENDING_KEY), anyInt())).thenReturn(2);
        when(settings.intValue(eq(AppointmentService.WAIT_WARNING_KEY), anyInt())).thenReturn(30);
        when(appointments.saveAndFlush(any())).thenAnswer(i -> {
            Appointment a = i.getArgument(0);
            if (a.getId() == null) a.setId(10L);
            return a;
        });

        AppointmentRowView view = mock(AppointmentRowView.class);
        when(view.getId()).thenReturn(10L);
        when(view.getVisitDate()).thenReturn(TODAY.toString());
        when(appointments.findRow(anyLong())).thenReturn(Optional.of(view));
    }

    @Test
    void checkInAssignedAppointmentLocksShiftAndAssignsNextQueueNumber() {
        Appointment a = new Appointment();
        a.setId(10L);
        a.setPatientId(77L);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setStartAt(TODAY.atTime(11, 15).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime());
        a.setStatus(Appointment.Status.BOOKED);
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        when(appointments.maxQueueNumber(900L)).thenReturn(4);

        var patch = new ReceptionPatientRequest("Nguyễn A", null, "Nữ", "012345678901", PHONE,
                "Hà Nội", "DN4010123456789", TODAY.plusMonths(6), (short) 80, "Penicillin");
        service.checkIn(10L, new CheckInRequest(null, null, patch));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CHECKED_IN);
        assertThat(a.getQueueNumber()).isEqualTo((short) 5);
        assertThat(a.getCheckedInAt()).isNotNull();
        verify(patients).updateAtReception(77L, patch);
    }

    @Test
    void checkInUnassignedAppointmentAllowsCurrentRunningSlotAndKeepsDesignatedFalse() {
        // Lúc 11:10, ô 11:00–11:15 đang diễn ra vẫn cho phép xếp khi check-in (TL Action Item #3)
        Appointment a = new Appointment();
        a.setId(10L);
        a.setPatientId(77L);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setStatus(Appointment.Status.BOOKED);
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        when(appointments.maxQueueNumber(900L)).thenReturn(0);

        service.checkIn(10L, new CheckInRequest(100L, LocalTime.of(11, 0), null));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CHECKED_IN);
        assertThat(a.getDoctorId()).isEqualTo(50L);
        assertThat(a.getShiftId()).isEqualTo(900L);
        assertThat(a.isDesignated()).isFalse();
        assertThat(a.getQueueNumber()).isEqualTo((short) 1);
    }

    @Test
    void checkInAppointmentWithoutProfileRequiresPatientInfo() {
        // Lịch đặt hộ không SĐT: chưa có hồ sơ, lễ tân phải nhập thông tin (remove-patient-relatives)
        Appointment a = noProfileAppointment();
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));

        assertCode(() -> service.checkIn(10L, null), "PATIENT_REQUIRED");
        assertCode(() -> service.checkIn(10L, new CheckInRequest(null, null, null)), "PATIENT_REQUIRED");

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.BOOKED);
        assertThat(a.getPatientId()).isNull();
        verify(patients, never()).findOrCreateFromReception(any());
        verify(appointments, never()).saveAndFlush(any());
    }

    @Test
    void checkInAppointmentWithoutProfileAttachesFoundOrCreatedProfile() {
        Appointment a = noProfileAppointment();
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        when(appointments.maxQueueNumber(900L)).thenReturn(2);
        var patch = new ReceptionPatientRequest("Trần Bé", null, "Nữ", null, PHONE, null, null, null, null, null);
        when(patients.findOrCreateFromReception(patch))
                .thenReturn(new PatientLite(88L, "BN000088", "Trần Bé", null, "Nữ", PHONE, null, null, null, null, null, null));

        service.checkIn(10L, new CheckInRequest(null, null, patch));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CHECKED_IN);
        assertThat(a.getPatientId()).isEqualTo(88L);
        assertThat(a.getPatientName()).isNull();
        assertThat(a.getQueueNumber()).isEqualTo((short) 3);
        verify(patients, never()).updateAtReception(any(), any());
    }

    @Test
    void checkInRejectsNonTodayAndNoShowAppointments() {
        Appointment future = new Appointment();
        future.setId(10L);
        future.setVisitDate(TODAY.plusDays(1));
        future.setWorkShiftId(1L);
        future.setStatus(Appointment.Status.BOOKED);
        when(appointments.lockById(10L)).thenReturn(Optional.of(future));
        assertCode(() -> service.checkIn(10L, null), "NOT_TODAY");

        future.setVisitDate(TODAY);
        future.setStatus(Appointment.Status.NO_SHOW);
        assertCode(() -> service.checkIn(10L, null), "NOT_CHECKIN_ELIGIBLE");
    }

    @Test
    void walkInBypassesPendingLimitAndSlotCapAndCreatesCheckedIn() {
        // Dù SĐT đã có 5 lịch BOOKED và ca đã đủ 18 lịch hẹn, khách vãng lai tại quầy vẫn được tiếp nhận (AC-09, AC-10)
        when(appointments.countPendingOn(eq(PHONE), any())).thenReturn(5L);
        when(appointments.countScheduledInShift(900L)).thenReturn(18L);
        when(appointments.maxQueueNumber(900L)).thenReturn(7);
        var newPatient = new ReceptionPatientRequest("Khách Vãng Lai", null, "Nam", null, PHONE, null, null, null, null, null);
        when(patients.createAtReceptionFull(newPatient))
                .thenReturn(new PatientLite(88L, "BN000088", "Khách Vãng Lai", null, "Nam", PHONE));

        service.walkIn(9L, new WalkInRequest(1L, 100L, PHONE, null, newPatient, null));

        verify(appointments, never()).lockPhone(any());
        verify(appointments).saveAndFlush(argThat(a -> a.getChannel() == Appointment.Channel.WALK_IN
                && a.getStatus() == Appointment.Status.CHECKED_IN
                && a.getQueueNumber() == (short) 8
                && a.getPatientId() == 88L));
    }

    @Test
    void walkInPushesEstimatedStartAtToNextAvailableTenMinuteSlot() {
        // Khung 19:00 đang có 1 người đang khám + 1 người chờ (slot 10p) -> khách vãng lai tiếp theo đẩy lên 19:20
        Clock evening1900 = Clock.fixed(ZonedDateTime.of(TODAY, LocalTime.of(19, 2), AppointmentService.CLINIC_ZONE).toInstant(),
                AppointmentService.CLINIC_ZONE);
        service.clock = evening1900;
        WorkShiftResponse evening = new WorkShiftResponse(3L, "Tối", LocalTime.of(17, 30), LocalTime.of(21, 0), "#0ea5e9", true);
        ClinicShift shiftEvening = new ClinicShift(902L, 13L, LocalTime.of(17, 30), LocalTime.of(21, 0), 10, 21);
        when(schedule.activeShift(3L)).thenReturn(evening);
        when(schedule.isAssigned(TODAY, 3L, 100L)).thenReturn(true);
        when(schedule.lockOrCreateClinicShift(eq(50L), eq(TODAY), any(), anyLong(), anyInt())).thenReturn(shiftEvening);
        when(appointments.maxQueueNumber(902L)).thenReturn(2);
        when(appointments.countInQueueInShift(902L)).thenReturn(2L);
        when(appointments.findActiveStartAtInShift(902L)).thenReturn(List.of(
                TODAY.atTime(19, 0).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime(),
                TODAY.atTime(19, 10).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime()));

        var newPatient = new ReceptionPatientRequest("Khách Tối", null, "Nữ", null, PHONE, null, null, null, null, null);
        when(patients.createAtReceptionFull(newPatient))
                .thenReturn(new PatientLite(89L, "BN000089", "Khách Tối", null, "Nữ", PHONE));

        service.walkIn(9L, new WalkInRequest(3L, 100L, PHONE, null, newPatient, null));

        var expected1920 = TODAY.atTime(19, 20).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime();
        verify(appointments).saveAndFlush(argThat(a -> a.getQueueNumber() == (short) 3
                && a.getStartAt() != null
                && a.getStartAt().isEqual(expected1920)));
    }

    @Test
    void markNoShowEnforcesStartTimeAndShiftStartThresholds() {
        Appointment a = new Appointment();
        a.setId(10L);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setStatus(Appointment.Status.BOOKED);
        // Lúc 11:10, lịch hẹn 11:15 chưa tới giờ → từ chối (AC-14)
        a.setStartAt(TODAY.atTime(11, 15).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime());
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        assertCode(() -> service.markNoShow(10L), "TOO_EARLY_FOR_NOSHOW");

        // Lịch hẹn 11:00 đã qua giờ bắt đầu → cho phép đánh dấu NO_SHOW (AC-13)
        a.setStartAt(TODAY.atTime(11, 0).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime());
        service.markNoShow(10L);
        assertThat(a.getStatus()).isEqualTo(Appointment.Status.NO_SHOW);
    }

    @Test
    void cancelAllowsCheckedInPatientLeavingMidWaitButBlocksInProgress() {
        Appointment checkedIn = new Appointment();
        checkedIn.setId(10L);
        checkedIn.setStatus(Appointment.Status.CHECKED_IN);
        when(appointments.lockById(10L)).thenReturn(Optional.of(checkedIn));

        service.cancel(10L, new CancelRequest("Khách bận việc gấp xin về"));
        assertThat(checkedIn.getStatus()).isEqualTo(Appointment.Status.CANCELLED);
        // Hồi quy patient-history: lễ tân vẫn hủy được lịch đã check-in, không áp hạn giờ, nay ghi thời điểm hủy
        assertThat(checkedIn.getCancelledAt()).isNotNull();

        Appointment inProgress = new Appointment();
        inProgress.setId(11L);
        inProgress.setStatus(Appointment.Status.IN_PROGRESS);
        when(appointments.lockById(11L)).thenReturn(Optional.of(inProgress));
        assertCode(() -> service.cancel(11L, new CancelRequest("xin về")), "NOT_CANCELLABLE");
    }

    @Test
    void reassignDoctorMovesCheckedInPatientToEndOfTargetQueue() {
        Appointment a = new Appointment();
        a.setId(10L);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setChannel(Appointment.Channel.STAFF);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setQueueNumber((short) 2);
        a.setDesignated(true);
        a.setDesignationFee(BigDecimal.valueOf(100_000));
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        when(appointments.maxQueueNumber(901L)).thenReturn(6);

        // Trùng bác sĩ hiện tại → SAME_DOCTOR
        assertCode(() -> service.reassignDoctor(10L, new ReassignRequest(100L, LocalTime.of(11, 15))), "SAME_DOCTOR");
        // Lịch đặt trước thiếu slot mới → SLOT_REQUIRED
        assertCode(() -> service.reassignDoctor(10L, new ReassignRequest(101L, null)), "SLOT_REQUIRED");

        service.reassignDoctor(10L, new ReassignRequest(101L, LocalTime.of(11, 15)));
        assertThat(a.getDoctorId()).isEqualTo(51L);
        assertThat(a.getShiftId()).isEqualTo(901L);
        assertThat(a.getQueueNumber()).isEqualTo((short) 7);
        // Phòng khám đổi bác sĩ thì bỏ phụ phí chỉ định (price-list AC-13)
        assertThat(a.getDesignationFee()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void queueComputesServerWaitedMinutesAndWarningFlag() {
        when(schedule.assignedUserIdsByShift(TODAY)).thenReturn(Map.of(1L, Set.of(100L)));
        when(catalog.bookingDoctorsByUser()).thenReturn(Map.of(100L, doctorA));
        when(catalog.doctorOptions()).thenReturn(List.of(new DoctorOption(100L, "BS A", 3L, "Nội tổng quát")));
        when(schedule.clinicShiftsOnDate(TODAY)).thenReturn(Map.of());
        when(catalog.roomNamesById()).thenReturn(Map.of(13L, "P101", 99L, "P999"));
        QueueRowView row = mock(QueueRowView.class);
        when(row.getAppointmentId()).thenReturn(10L);
        when(row.getBookingCode()).thenReturn("ABCD2345");
        when(row.getQueueNumber()).thenReturn((short) 1);
        when(row.getPatientId()).thenReturn(77L);
        when(row.getPatientCode()).thenReturn("BN000077");
        when(row.getPatientName()).thenReturn("Nguyễn A");
        when(row.getPhone()).thenReturn(PHONE);
        when(row.getAllergyNote()).thenReturn("Hải sản");
        when(row.getChannel()).thenReturn("STAFF");
        when(row.getStatus()).thenReturn("CHECKED_IN");
        when(row.getDoctorUserId()).thenReturn(100L);
        when(row.getDoctorName()).thenReturn("BS A");
        when(row.getRoomName()).thenReturn("P999");
        when(row.getWorkShiftId()).thenReturn(1L);
        when(row.getCheckedInAt()).thenReturn(
                ZonedDateTime.of(TODAY, LocalTime.of(10, 35), AppointmentService.CLINIC_ZONE).toInstant());
        when(appointments.findQueueRows(TODAY, 1L, 0L)).thenReturn(List.of(row));

        var cards = service.queue(1L, null);
        assertThat(cards).hasSize(1);
        // Ưu tiên tên phòng thực tế của ca khám (P999) thay vì phòng mặc định P101
        assertThat(cards.get(0).roomName()).isEqualTo("P999");
        var item = cards.get(0).items().get(0);
        // 10:35 → 11:10 = 35 phút > ngưỡng 30 phút
        assertThat(item.waitedMinutes()).isEqualTo(35);
        assertThat(item.waitWarning()).isTrue();
        assertThat(item.allergyNote()).isEqualTo("Hải sản");
    }

    @Test
    void shiftDoctorsKeepsEndingSoonWarningInFinalSecondsBeforeShiftEnds() {
        // Lúc 11:29:30 (còn 30 giây trước 11:30), endingSoon vẫn phải bật = true và minutesRemaining làm tròn lên = 1
        service.clock = Clock.fixed(ZonedDateTime.of(TODAY, LocalTime.of(11, 29, 30), AppointmentService.CLINIC_ZONE).toInstant(),
                AppointmentService.CLINIC_ZONE);
        when(schedule.doctorsOnShift(TODAY, 1L, null)).thenReturn(List.of(new DoctorOption(100L, "BS A", 3L, "Nội")));
        when(catalog.bookingDoctorsByUser()).thenReturn(Map.of(100L, doctorA));
        when(schedule.clinicShiftsByDoctor(TODAY, 1L)).thenReturn(Map.of());
        when(catalog.roomNamesById()).thenReturn(Map.of(13L, "P101"));
        when(appointments.findDoctorShiftCounts(TODAY, 1L)).thenReturn(List.of());

        var loads = service.shiftDoctors(TODAY, 1L, null);
        assertThat(loads).hasSize(1);
        assertThat(loads.get(0).endingSoon()).isTrue();
        assertThat(loads.get(0).minutesRemaining()).isEqualTo(1);
    }

    @Test
    void scheduleAndRejectDoctorRequestTransitionsStatusCleanly() {
        DoctorRequest pending = new DoctorRequest();
        pending.setId(5L);
        pending.setDoctorUserId(100L);
        pending.setRequestedDate(TODAY.plusDays(1));
        pending.setWorkShiftId(1L);
        pending.setPhone(PHONE);
        pending.setFullName("Trần B");
        pending.setSymptoms("Đau đầu, chóng mặt 2 ngày");
        pending.setBookerUserId(88L);
        pending.setStatus(DoctorRequest.Status.PENDING);
        when(doctorRequests.lockById(5L)).thenReturn(Optional.of(pending));
        when(schedule.isAssigned(TODAY.plusDays(1), 1L, 101L)).thenReturn(true);
        when(schedule.lockOrCreateClinicShift(eq(51L), eq(TODAY.plusDays(1)), any(), anyLong(), anyInt())).thenReturn(shiftB);
        when(prices.designationFee(3L)).thenReturn(new BigDecimal("100000"));
        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Trần B", null, null, PHONE));

        StaffDoctorRequestView sView = mock(StaffDoctorRequestView.class);
        when(sView.getId()).thenReturn(5L);
        when(sView.getRequestedDate()).thenReturn(TODAY.plusDays(1).toString());
        when(sView.getStatus()).thenReturn("SCHEDULED");
        when(doctorRequests.findStaffRow(5L)).thenReturn(Optional.of(sView));

        // Đổi sang bác sĩ B (101L) theo thỏa thuận với khách (AC-22)
        requestService.scheduleByStaff(9L, 5L,
                new ScheduleDoctorRequest(TODAY.plusDays(1), 1L, 101L, LocalTime.of(8, 0), PHONE, 77L, null));

        assertThat(pending.getStatus()).isEqualTo(DoctorRequest.Status.SCHEDULED);
        assertThat(pending.getAppointmentId()).isEqualTo(10L);
        assertThat(pending.getHandledByUserId()).isEqualTo(9L);
        verify(appointments).saveAndFlush(argThat(a -> a.isDesignated()
                && new BigDecimal("100000").compareTo(a.getDesignationFee()) == 0
                && "Đau đầu, chóng mặt 2 ngày".equals(a.getSymptoms())
                && Long.valueOf(88L).equals(a.getBookedByUserId())));

        // Đã SCHEDULED thì không thể từ chối lại
        assertCode(() -> requestService.rejectByStaff(9L, 5L, new RejectDoctorRequest("Đổi ý")), "REQUEST_ALREADY_HANDLED");
    }

    @Test
    void walkInPersistsSymptomsWhenProvided() {
        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Lê C", null, null, PHONE));
        when(appointments.maxQueueNumber(900L)).thenReturn(2);

        service.walkIn(9L, new WalkInRequest(1L, 100L, PHONE, 77L, null, null, "  Sốt cao 39 độ  "));

        verify(appointments).saveAndFlush(argThat(a -> a.getChannel() == Appointment.Channel.WALK_IN
                && "Sốt cao 39 độ".equals(a.getSymptoms())
                && a.getQueueNumber() == (short) 3));
    }

    @Test
    void staffRescheduleMovesSlotAndAllowsMoreThanTwoReschedules() {
        Appointment a = new Appointment();
        a.setId(10L);
        a.setBookingCode("RCP12345");
        a.setPatientId(77L);
        a.setBookerPhone(PHONE);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setSpecialtyId(3L);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setStartAt(TODAY.atTime(11, 0).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime());
        a.setStatus(Appointment.Status.BOOKED);
        a.setRescheduleCount((short) 2);
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        when(schedule.isAssigned(TODAY.plusDays(1), 1L, 101L)).thenReturn(true);
        when(schedule.lockOrCreateClinicShift(eq(51L), eq(TODAY.plusDays(1)), any(), anyLong(), anyInt())).thenReturn(shiftB);
        when(prices.designationFee(3L)).thenReturn(new BigDecimal("100000"));

        // Đổi giờ trong chính ca đang đầy (sameShift = true) vẫn phải thành công (11:15 > 11:10 hiện tại)
        when(appointments.countByShiftIdAndStatusNot(900L, Appointment.Status.CANCELLED)).thenReturn(18L);
        service.rescheduleByStaff(10L, new StaffRescheduleRequest(TODAY, 1L, null, 100L, LocalTime.of(11, 15)));
        assertThat(a.getShiftId()).isEqualTo(900L);
        assertThat(a.getStartAt().atZoneSameInstant(AppointmentService.CLINIC_ZONE).toLocalTime())
                .isEqualTo(LocalTime.of(11, 15));

        // Đã đổi 2 lần trước đó nhưng Lễ tân vẫn đổi được và giữ nguyên rescheduleCount = 2
        service.rescheduleByStaff(10L, new StaffRescheduleRequest(TODAY.plusDays(1), 1L, null, 101L, LocalTime.of(8, 30)));
        assertThat(a.getDoctorId()).isEqualTo(51L);
        assertThat(a.getShiftId()).isEqualTo(901L);
        assertThat(a.isDesignated()).isTrue();
        assertThat(a.getDesignationFee()).isEqualByComparingTo("100000");
        assertThat(a.getRescheduleCount()).isEqualTo((short) 2);

        // Chuyển về lịch chưa chỉ định bác sĩ → xóa doctor/shift/startAt và phí chỉ định về 0
        when(catalog.activeSpecialtyOptions())
                .thenReturn(List.of(new vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption(3L, "Nội tổng quát")));
        service.rescheduleByStaff(10L, new StaffRescheduleRequest(TODAY.plusDays(2), 1L, 3L, null, null));
        assertThat(a.getDoctorId()).isNull();
        assertThat(a.getShiftId()).isNull();
        assertThat(a.getStartAt()).isNull();
        assertThat(a.isDesignated()).isFalse();
        assertThat(a.getDesignationFee()).isEqualByComparingTo("0");

        // Trùng lịch hiện tại → 400 SAME_SCHEDULE; đổi sang CHECKED_IN → 409 NOT_RESCHEDULABLE
        assertCode(() -> service.rescheduleByStaff(10L,
                new StaffRescheduleRequest(TODAY.plusDays(2), 1L, 3L, null, null)), "SAME_SCHEDULE");
        a.setStatus(Appointment.Status.CHECKED_IN);
        assertCode(() -> service.rescheduleByStaff(10L,
                new StaffRescheduleRequest(TODAY.plusDays(3), 1L, 3L, null, null)), "NOT_RESCHEDULABLE");
    }

    @Test
    void receptionActionsSendInAppNotificationsAndDeduplicateSameRecipient() {
        NotificationService notif = mock(NotificationService.class);
        AppointmentService apptWithNotif = new AppointmentService(appointments, schedule, catalog, patients,
                settings, auth, prices, notif);
        apptWithNotif.clock = service.clock;
        DoctorRequestService reqWithNotif = new DoctorRequestService(doctorRequests, catalog, schedule, auth,
                apptWithNotif, notif, patients);
        reqWithNotif.clock = requestService.clock;

        // 1. ownerUserId == bookedByUserId (cùng user 88L) → chỉ gửi 1 lần khi reschedule/reassign/cancel
        Appointment a = new Appointment();
        a.setId(10L);
        a.setBookingCode("NTF12345");
        a.setPatientId(77L);
        a.setBookedByUserId(88L);
        a.setBookerPhone(PHONE);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setStartAt(TODAY.atTime(11, 0).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime());
        a.setStatus(Appointment.Status.BOOKED);
        when(appointments.lockById(10L)).thenReturn(Optional.of(a));
        when(patients.ownerUserIdOf(77L)).thenReturn(Optional.of(88L));
        when(schedule.isAssigned(TODAY.plusDays(1), 1L, 101L)).thenReturn(true);
        when(schedule.lockOrCreateClinicShift(eq(51L), eq(TODAY.plusDays(1)), any(), anyLong(), anyInt())).thenReturn(shiftB);

        AppointmentRowView view = mock(AppointmentRowView.class);
        when(view.getId()).thenReturn(10L);
        when(view.getBookingCode()).thenReturn("NTF12345");
        when(view.getVisitDate()).thenReturn(TODAY.plusDays(1).toString());
        when(view.getDoctorName()).thenReturn("BS B");
        when(view.getRoomName()).thenReturn("P102");
        when(appointments.findRow(10L)).thenReturn(Optional.of(view));

        apptWithNotif.rescheduleByStaff(10L,
                new StaffRescheduleRequest(TODAY.plusDays(1), 1L, null, 101L, LocalTime.of(8, 0)), 9L);
        verify(notif, times(1)).sendInApp(eq(88L), eq(Notification.Type.APPOINTMENT_RESCHEDULED), eq(10L),
                any(), any(), eq(9L));

        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setVisitDate(TODAY);
        a.setDoctorId(50L);
        apptWithNotif.reassignDoctor(10L, new ReassignRequest(101L, LocalTime.of(11, 15)), 9L);
        verify(notif, times(1)).sendInApp(eq(88L), eq(Notification.Type.APPOINTMENT_REASSIGNED), eq(10L),
                any(), any(), eq(9L));

        apptWithNotif.cancel(10L, new CancelRequest("Khách bận"), 9L);
        verify(notif, times(1)).sendInApp(eq(88L), eq(Notification.Type.APPOINTMENT_CANCELLED), eq(10L),
                any(), any(), eq(9L));

        // 1b. ownerUserId != bookedByUserId (đặt hộ người thân có tài khoản riêng) → gửi đủ cả 2 tài khoản
        a.setStatus(Appointment.Status.BOOKED);
        when(patients.ownerUserIdOf(77L)).thenReturn(Optional.of(99L));
        apptWithNotif.cancel(10L, new CancelRequest("Phòng khám điều chỉnh"), 9L);
        verify(notif, times(1)).sendInApp(eq(99L), eq(Notification.Type.APPOINTMENT_CANCELLED), eq(10L),
                any(), any(), eq(9L));
        verify(notif, times(2)).sendInApp(eq(88L), eq(Notification.Type.APPOINTMENT_CANCELLED), eq(10L),
                any(), any(), eq(9L));

        // 2. Khách vãng lai không có tài khoản → không gửi thêm thông báo (tổng APPOINTMENT_CANCELLED vẫn là 3), không lỗi
        a.setPatientId(78L);
        a.setBookedByUserId(null);
        a.setStatus(Appointment.Status.BOOKED);
        when(patients.ownerUserIdOf(78L)).thenReturn(Optional.empty());
        apptWithNotif.cancel(10L, new CancelRequest("Khách hủy"), 9L);
        verify(notif, times(3)).sendInApp(anyLong(), eq(Notification.Type.APPOINTMENT_CANCELLED), anyLong(),
                any(), any(), anyLong());

        // 3. Yêu cầu bác sĩ của tài khoản 88L → gửi SCHEDULED & REJECTED
        DoctorRequest req1 = new DoctorRequest();
        req1.setId(5L);
        req1.setDoctorUserId(100L);
        req1.setRequestedDate(TODAY.plusDays(1));
        req1.setWorkShiftId(1L);
        req1.setPhone(PHONE);
        req1.setFullName("Trần B");
        req1.setBookerUserId(88L);
        req1.setStatus(DoctorRequest.Status.PENDING);
        when(doctorRequests.lockById(5L)).thenReturn(Optional.of(req1));
        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Trần B", null, null, PHONE));
        StaffDoctorRequestView sView = mock(StaffDoctorRequestView.class);
        when(sView.getId()).thenReturn(5L);
        when(sView.getRequestedDate()).thenReturn(TODAY.plusDays(1).toString());
        when(sView.getStatus()).thenReturn("SCHEDULED");
        when(doctorRequests.findStaffRow(5L)).thenReturn(Optional.of(sView));

        reqWithNotif.scheduleByStaff(9L, 5L,
                new ScheduleDoctorRequest(TODAY.plusDays(1), 1L, 101L, LocalTime.of(8, 0), PHONE, 77L, null));
        verify(notif, times(1)).sendInApp(eq(88L), eq(Notification.Type.DOCTOR_REQUEST_SCHEDULED), eq(10L),
                any(), any(), eq(9L));

        DoctorRequest req2 = new DoctorRequest();
        req2.setId(6L);
        req2.setRequestedDate(TODAY.plusDays(1));
        req2.setBookerUserId(88L);
        req2.setStatus(DoctorRequest.Status.PENDING);
        when(doctorRequests.lockById(6L)).thenReturn(Optional.of(req2));
        when(doctorRequests.findStaffRow(6L)).thenReturn(Optional.of(sView));

        reqWithNotif.rejectByStaff(9L, 6L, new RejectDoctorRequest("Bác sĩ đi công tác"));
        verify(notif, times(1)).sendInApp(eq(88L), eq(Notification.Type.DOCTOR_REQUEST_REJECTED), eq(6L),
                any(), any(), eq(9L));
    }

    @Test
    void listByPatientValidatesActivePatientAndReturnsPagedHistory() {
        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Trần B", null, null, PHONE));
        AppointmentRowView view = mock(AppointmentRowView.class);
        when(view.getId()).thenReturn(100L);
        when(view.getBookingCode()).thenReturn("MS9001");
        when(view.getVisitDate()).thenReturn(TODAY.toString());
        when(view.getStatus()).thenReturn("DONE");
        when(appointments.searchRowsByPatient(77L, 10, 0L)).thenReturn(List.of(view));
        when(appointments.countRowsByPatient(77L)).thenReturn(1L);

        Page<AppointmentRow> res = service.listByPatient(77L, 0, 10);

        assertThat(res.getTotalElements()).isEqualTo(1);
        assertThat(res.getContent()).singleElement().satisfies(r -> {
            assertThat(r.bookingCode()).isEqualTo("MS9001");
            assertThat(r.status()).isEqualTo("DONE");
        });
    }

    @Test
    void listByPatientRejectsMissingPatientWithoutQueryingAppointments() {
        when(patients.requireActive(999L)).thenThrow(ApiException.notFound("PATIENT_NOT_FOUND", "Không tồn tại"));

        assertCode(() -> service.listByPatient(999L, 0, 10), "PATIENT_NOT_FOUND");
        verify(appointments, never()).searchRowsByPatient(anyLong(), anyInt(), anyLong());
    }

    @Test
    void reorderQueueInsertsAndShiftsWithGapsAndNotifiesPatientsDoctorAndSseHub() {
        Appointment a2 = checkedInAppt(20L, 102L, (short) 2, 2002L);
        Appointment a4 = checkedInAppt(40L, 104L, (short) 4, null);
        Appointment a5 = checkedInAppt(50L, 105L, (short) 5, 2005L);
        when(appointments.findById(50L)).thenReturn(Optional.of(a5));
        when(schedule.lockClinicShift(900L)).thenReturn(shiftA);
        when(appointments.findCheckedInByShiftOrderByQueue(900L)).thenReturn(List.of(a2, a4, a5));

        when(patients.ownerUserIdOf(102L)).thenReturn(Optional.of(2002L));
        when(patients.ownerUserIdOf(104L)).thenReturn(Optional.empty());
        when(patients.ownerUserIdOf(105L)).thenReturn(Optional.of(2005L));

        AppointmentRowView v2 = mockQueueRowView(20L, "MS02", "Nguyễn Hai", (short) 4, 100L);
        AppointmentRowView v4 = mockQueueRowView(40L, "MS04", "Trần Bốn", (short) 5, 100L);
        AppointmentRowView v5 = mockQueueRowView(50L, "MS05", "Lê Năm", (short) 2, 100L);
        when(appointments.findRow(20L)).thenReturn(Optional.of(v2));
        when(appointments.findRow(40L)).thenReturn(Optional.of(v4));
        when(appointments.findRow(50L)).thenReturn(Optional.of(v5));

        AppointmentRow res = service.reorderQueue(50L, new ReorderQueueRequest(ReorderQueueAction.SET, (short) 2), 9L);

        assertThat(res.queueNumber()).isEqualTo((short) 2);
        assertThat(a5.getQueueNumber()).isEqualTo((short) 2);
        assertThat(a2.getQueueNumber()).isEqualTo((short) 4);
        assertThat(a4.getQueueNumber()).isEqualTo((short) 5);
        verify(appointments).clearQueueNumbers(List.of(50L, 20L, 40L));
        verify(appointments).saveAllAndFlush(List.of(a5, a2, a4));
        verify(hub).broadcastRefresh(50L);

        verify(notifications).sendInApp(eq(2005L), eq(Notification.Type.QUEUE_REORDERED), eq(50L),
                argThat(c -> c.contains("#5") && c.contains("#2")), any(), eq(9L));
        verify(notifications).sendInApp(eq(2002L), eq(Notification.Type.QUEUE_REORDERED), eq(20L),
                argThat(c -> c.contains("#2") && c.contains("#4")), any(), eq(9L));
        verify(notifications).sendInApp(eq(100L), eq(Notification.Type.QUEUE_REORDERED), eq(50L),
                argThat(c -> c.contains("Lê Năm") && c.contains("#5") && c.contains("#2")), any(), eq(9L));
    }

    @Test
    void reorderQueueRejectsNonCheckedInAndBoundaryActions() {
        Appointment inProgress = checkedInAppt(11L, 101L, (short) 1, null);
        inProgress.setStatus(Appointment.Status.IN_PROGRESS);
        when(appointments.findById(11L)).thenReturn(Optional.of(inProgress));
        assertCode(() -> service.reorderQueue(11L, new ReorderQueueRequest(ReorderQueueAction.UP, null), 9L),
                "CANNOT_REORDER_QUEUE");

        Appointment a2 = checkedInAppt(20L, 102L, (short) 2, null);
        Appointment a3 = checkedInAppt(30L, 103L, (short) 3, null);
        when(appointments.findById(20L)).thenReturn(Optional.of(a2));
        when(schedule.lockClinicShift(900L)).thenReturn(shiftA);
        when(appointments.findCheckedInByShiftOrderByQueue(900L)).thenReturn(List.of(a2, a3));

        assertCode(() -> service.reorderQueue(20L, new ReorderQueueRequest(ReorderQueueAction.UP, null), 9L),
                "QUEUE_ALREADY_FIRST");
        assertCode(() -> service.reorderQueue(20L, new ReorderQueueRequest(ReorderQueueAction.SET, (short) 2), 9L),
                "QUEUE_UNCHANGED");
        assertCode(() -> service.reorderQueue(20L, new ReorderQueueRequest(ReorderQueueAction.SET, (short) 1), 9L),
                "QUEUE_TARGET_INVALID");

        // Ca đang được bác sĩ gọi loa (callCount > 0) không được phép bị đẩy lùi STT
        a2.setCallCount((short) 1);
        when(appointments.findById(30L)).thenReturn(Optional.of(a3));
        assertCode(() -> service.reorderQueue(30L, new ReorderQueueRequest(ReorderQueueAction.UP, null), 9L),
                "PATIENT_BEING_CALLED");
        assertCode(() -> service.reorderQueue(20L, new ReorderQueueRequest(ReorderQueueAction.DOWN, null), 9L),
                "PATIENT_BEING_CALLED");
    }

    private static Appointment checkedInAppt(Long id, Long patientId, short queueNumber, Long bookedByUserId) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setPatientId(patientId);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setQueueNumber(queueNumber);
        a.setBookedByUserId(bookedByUserId);
        return a;
    }

    private static AppointmentRowView mockQueueRowView(Long id, String code, String name, short queueNumber, Long doctorUserId) {
        AppointmentRowView v = mock(AppointmentRowView.class);
        when(v.getId()).thenReturn(id);
        when(v.getBookingCode()).thenReturn(code);
        when(v.getVisitDate()).thenReturn(TODAY.toString());
        when(v.getPatientName()).thenReturn(name);
        when(v.getQueueNumber()).thenReturn(queueNumber);
        when(v.getDoctorUserId()).thenReturn(doctorUserId);
        when(v.getDoctorName()).thenReturn("BS A");
        when(v.getRoomName()).thenReturn("P101");
        when(v.getStatus()).thenReturn("CHECKED_IN");
        return v;
    }

    /** Lịch đặt hộ không SĐT hôm nay, đã xếp bác sĩ A, chưa gắn hồ sơ. */
    private static Appointment noProfileAppointment() {
        Appointment a = new Appointment();
        a.setId(10L);
        a.setPatientName("Trần Bé");
        a.setBookerPhone(PHONE);
        a.setVisitDate(TODAY);
        a.setWorkShiftId(1L);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setStartAt(TODAY.atTime(11, 15).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime());
        a.setStatus(Appointment.Status.BOOKED);
        return a;
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }
}
