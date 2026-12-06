package vn.medischedule.booking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.AppointmentDtos.PatientRescheduleRequest;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.MyAppointmentView;
import vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.schedule.dto.ScheduleDtos.ClinicShift;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.WorkScheduleService;
import vn.medischedule.system.service.SystemSettingService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bệnh nhân đổi lịch (spec patient-reschedule, TL Action Item 3, 4, 7). Không Spring, không DB.
 * Bây giờ = 28/11/2026 09:00 giờ VN. Lịch hiện tại: 29/11 buổi Sáng 08:00 với BS A (user 100, staff 50); tài khoản 20 sở
 * hữu hồ sơ 44; hồ sơ 99 không thuộc tài khoản.
 */
class PatientRescheduleServiceTest {

    AppointmentRepository appointments = mock(AppointmentRepository.class);
    WorkScheduleService schedule = mock(WorkScheduleService.class);
    ClinicCatalogService catalog = mock(ClinicCatalogService.class);
    PatientService patients = mock(PatientService.class);
    SystemSettingService settings = mock(SystemSettingService.class);
    AuthService auth = mock(AuthService.class);
    PriceListService prices = mock(PriceListService.class);
    AppointmentService service = new AppointmentService(appointments, schedule, catalog, patients, settings, auth, prices);

    {
        when(prices.designationFee(any())).thenReturn(BigDecimal.ZERO);
    }

    static final LocalDate TODAY = LocalDate.of(2026, 11, 28);
    static final LocalDate TOMORROW = TODAY.plusDays(1);
    static final Long ME = 20L;
    static final String PHONE = "0912000111";
    WorkShiftResponse morning = new WorkShiftResponse(1L, "Sáng", LocalTime.of(7, 0), LocalTime.of(11, 30), "#000000", true);
    WorkShiftResponse afternoon = new WorkShiftResponse(2L, "Chiều", LocalTime.of(13, 0), LocalTime.of(17, 0), "#000000", true);
    BookingDoctorInfo doctorA = new BookingDoctorInfo(50L, 100L, "BS A", 3L, "Nhi", 15, 13L, "P101");
    BookingDoctorInfo doctorB = new BookingDoctorInfo(51L, 101L, "BS B", 3L, "Nhi", 15, 14L, "P102");
    ClinicShift shiftB = new ClinicShift(901L, 14L, LocalTime.of(7, 0), LocalTime.of(11, 30), 15, 18);

    Appointment a;

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(TODAY.atTime(9, 0).atZone(AppointmentService.CLINIC_ZONE).toInstant(),
                AppointmentService.CLINIC_ZONE);
        when(settings.intValue(eq(AppointmentService.CANCEL_BEFORE_KEY), anyInt())).thenReturn(2);
        when(settings.intValue(eq(AppointmentService.MAX_PENDING_KEY), anyInt())).thenReturn(2);
        when(schedule.activeShift(1L)).thenReturn(morning);
        when(schedule.activeShift(2L)).thenReturn(afternoon);
        when(schedule.shiftInfo(1L)).thenReturn(morning);
        when(catalog.bookingDoctor(100L)).thenReturn(doctorA);
        when(catalog.bookingDoctor(101L)).thenReturn(doctorB);
        when(catalog.activeSpecialtyOptions()).thenReturn(List.of(new SpecialtyOption(3L, "Nhi")));
        when(schedule.isAssigned(any(), anyLong(), anyLong())).thenReturn(true);
        when(schedule.lockOrCreateClinicShift(eq(51L), any(), any(), anyLong(), anyInt())).thenReturn(shiftB);
        when(appointments.findTakenStartAt(anyLong(), any(), any())).thenReturn(List.of());
        when(patients.isOwnedBy(44L, ME)).thenReturn(true);
        when(appointments.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        MyAppointmentView view = mock(MyAppointmentView.class);
        when(view.getId()).thenReturn(1L);
        when(view.getStatus()).thenReturn("BOOKED");
        when(view.getVisitDate()).thenReturn(TOMORROW.toString());
        when(appointments.findMyRow(eq(ME), anyLong())).thenReturn(Optional.of(view));

        a = new Appointment();
        a.setId(1L);
        a.setBookingCode("MAU24AAA");
        a.setPatientId(44L);
        a.setBookerPhone(PHONE);
        a.setChannel(Appointment.Channel.WEB);
        a.setSymptoms("Ho");
        a.setVisitDate(TOMORROW);
        a.setWorkShiftId(1L);
        a.setSpecialtyId(3L);
        a.setShiftId(900L);
        a.setDoctorId(50L);
        a.setStartAt(at(TOMORROW.atTime(8, 0)));
        a.setDesignated(true);
        a.setDesignationFee(BigDecimal.valueOf(100_000));
        a.setStatus(Appointment.Status.BOOKED);
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));
    }

    // ---------- Thứ tự kiểm: khóa → phạm vi → trạng thái → số lần → hạn → trùng ----------

    @Test
    void missingIsNotFound() {
        when(appointments.lockById(9L)).thenReturn(Optional.empty());
        assertCode(() -> service.rescheduleByPatient(ME, 9L, req(TODAY.plusDays(2), 1L, null, 101L)), "APPOINTMENT_NOT_FOUND");
    }

    @Test
    void otherAccountIsNotFoundBeforeAnyOtherCheck() {
        a.setPatientId(99L);
        a.setBookedByUserId(21L);
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setRescheduleCount((short) 2);
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L)), "APPOINTMENT_NOT_FOUND");
        assertUnchanged();
    }

    @Test
    void bookedForOutsideAccountCanBeRescheduledByBooker() {
        a.setPatientId(99L);
        a.setBookedByUserId(ME);
        service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L));
        assertThat(a.getRescheduleCount()).isEqualTo((short) 1);
    }

    @Test
    void notBookedBeforeLimit() {
        a.setStatus(Appointment.Status.CANCELLED);
        a.setRescheduleCount((short) 2);
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L)), "NOT_RESCHEDULABLE");
    }

    @Test
    void limitBeforeDeadline() {
        a.setRescheduleCount((short) 2);
        a.setStartAt(at(TODAY.atTime(9, 30))); // vừa đủ 2 lần vừa quá hạn → báo số lần trước
        a.setVisitDate(TODAY);
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L)), "RESCHEDULE_LIMIT");
        assertThat(a.getRescheduleCount()).isEqualTo((short) 2);
        verify(appointments, never()).saveAndFlush(any());
    }

    @Test
    void deadlineOfCurrentAppointmentBeforeSameSchedule() {
        a.setVisitDate(TODAY);
        a.setStartAt(at(TODAY.atTime(10, 59))); // hạn 08:59 < 09:00
        assertThatThrownBy(() -> service.rescheduleByPatient(ME, 1L, req(TODAY, 1L, null, 100L)))
                .isInstanceOf(ApiException.class).extracting("code", "message")
                .containsExactly("RESCHEDULE_TOO_LATE", "Chỉ đổi được trước giờ hẹn 2 giờ. Vui lòng gọi phòng khám.");
    }

    @Test
    void exactlyAtDeadlineIsAllowed() {
        a.setVisitDate(TODAY);
        a.setStartAt(at(TODAY.atTime(11, 0))); // hạn = 09:00 = bây giờ
        service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L));
        assertThat(a.getRescheduleCount()).isEqualTo((short) 1);
    }

    // ---------- Trùng lịch hiện tại (AC-09) ----------

    @Test
    void sameDoctorSameDayAndShiftIsRejectedAndNotCounted() {
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TOMORROW, 1L, null, 100L)), "SAME_SCHEDULE");
        assertUnchanged();
        verify(schedule, never()).lockOrCreateClinicShift(anyLong(), any(), any(), anyLong(), anyInt());
    }

    @Test
    void unassignedSameSpecialtyIsSameButDoctorToUnassignedIsNot() {
        a.setShiftId(null);
        a.setDoctorId(null);
        a.setStartAt(null);
        a.setDesignated(false);
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TOMORROW, 1L, 3L, null)), "SAME_SCHEDULE");

        // Lịch có bác sĩ → không chọn bác sĩ cùng ngày/buổi: là thay đổi (chuyển sang chưa xếp)
        setUp();
        service.rescheduleByPatient(ME, 1L, req(TOMORROW, 1L, 3L, null));
        assertThat(a.getDoctorId()).isNull();
    }

    @Test
    void invalidDoctorOnSameDayGetsBookingErrorNotSameSchedule() {
        when(catalog.bookingDoctor(102L))
                .thenThrow(ApiException.badRequest("DOCTOR_UNAVAILABLE", "Bác sĩ hiện không nhận đặt lịch"));
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TOMORROW, 1L, null, 102L)), "DOCTOR_UNAVAILABLE");
        assertUnchanged();
    }

    // ---------- Thành công ----------

    @Test
    void doctorToOtherDoctorGetsEarliestFreeSlotKeepsCodeAndCounts() {
        when(prices.designationFee(3L)).thenReturn(BigDecimal.valueOf(120_000));
        when(appointments.findTakenStartAt(eq(51L), any(), any()))
                .thenReturn(List.of(at(TODAY.plusDays(2).atTime(7, 0))));

        service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L));

        assertThat(a.getVisitDate()).isEqualTo(TODAY.plusDays(2));
        assertThat(a.getDoctorId()).isEqualTo(51L);
        assertThat(a.getShiftId()).isEqualTo(901L);
        assertThat(a.getStartAt()).isEqualTo(at(TODAY.plusDays(2).atTime(7, 15)));
        assertThat(a.isDesignated()).isTrue();
        assertThat(a.getRescheduleCount()).isEqualTo((short) 1);
        assertThat(a.getBookingCode()).isEqualTo("MAU24AAA");
        assertThat(a.getPatientId()).isEqualTo(44L);
        assertThat(a.getSymptoms()).isEqualTo("Ho");
        assertThat(a.getChannel()).isEqualTo(Appointment.Channel.WEB);
        // Phí tính lại theo mức đang áp dụng của khoa bác sĩ mới (price-list AC-16)
        assertThat(a.getDesignationFee()).isEqualByComparingTo(BigDecimal.valueOf(120_000));
        verify(appointments).lockPhone(PHONE);
        verify(appointments).countPendingOnExcluding(PHONE, TODAY.plusDays(2), 1L);
        verify(appointments, never()).countPendingOn(anyString(), any());
    }

    @Test
    void doctorToUnassignedClearsShiftDoctorTimeAndDesignation() {
        service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(3), 2L, 3L, null));

        assertThat(a.getVisitDate()).isEqualTo(TODAY.plusDays(3));
        assertThat(a.getWorkShiftId()).isEqualTo(2L);
        assertThat(a.getSpecialtyId()).isEqualTo(3L);
        assertThat(a.getShiftId()).isNull();
        assertThat(a.getDoctorId()).isNull();
        assertThat(a.getStartAt()).isNull();
        assertThat(a.isDesignated()).isFalse();
        assertThat(a.getRescheduleCount()).isEqualTo((short) 1);
    }

    @Test
    void unassignedToDoctorIsDesignated() {
        a.setShiftId(null);
        a.setDoctorId(null);
        a.setStartAt(null);
        a.setDesignated(false);
        service.rescheduleByPatient(ME, 1L, req(TOMORROW, 1L, null, 101L));
        assertThat(a.getDoctorId()).isEqualTo(51L);
        assertThat(a.isDesignated()).isTrue();
        assertThat(a.getStartAt()).isEqualTo(at(TOMORROW.atTime(7, 0)));
    }

    // ---------- Lỗi khi xếp lịch mới: không tính lần đổi ----------

    @Test
    void perDayLimitExcludesThisAppointment() {
        when(appointments.countPendingOnExcluding(PHONE, TODAY.plusDays(2), 1L)).thenReturn(2L);
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L)), "TOO_MANY_PENDING");
        assertThat(a.getRescheduleCount()).isZero();
        verify(appointments, never()).saveAndFlush(any());

        // Cùng ngày khám của chính lịch: 1 lịch khác + chính nó → không chặn
        when(appointments.countPendingOnExcluding(PHONE, TOMORROW, 1L)).thenReturn(1L);
        service.rescheduleByPatient(ME, 1L, req(TOMORROW, 2L, 3L, null));
        assertThat(a.getRescheduleCount()).isEqualTo((short) 1);
    }

    @Test
    void doctorFullOrInvalidDateKeepsAppointmentAndCount() {
        when(schedule.lockOrCreateClinicShift(eq(51L), any(), any(), anyLong(), anyInt()))
                .thenReturn(new ClinicShift(901L, 14L, LocalTime.of(7, 0), LocalTime.of(7, 30), 15, 2));
        when(appointments.findTakenStartAt(eq(51L), any(), any())).thenReturn(List.of(
                at(TODAY.plusDays(2).atTime(7, 0)), at(TODAY.plusDays(2).atTime(7, 15))));
        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(2), 1L, null, 101L)), "DOCTOR_FULL");
        assertUnchanged();

        assertCode(() -> service.rescheduleByPatient(ME, 1L, req(TODAY.plusDays(7), 1L, null, null)), "DATE_OUT_OF_RANGE");
        assertUnchanged();
        verify(appointments, never()).saveAndFlush(any());
    }

    // ---------- Đọc ----------

    @Test
    void listMarksReschedulableByCountAndDeadline() {
        MyAppointmentView ok = listView(1L, (short) 1, TOMORROW.atTime(8, 0));
        MyAppointmentView full = listView(2L, (short) 2, TOMORROW.atTime(8, 0));
        MyAppointmentView late = listView(3L, (short) 0, TODAY.atTime(10, 0));
        when(appointments.findMyRows(any(), any())).thenReturn(List.of(ok, full, late));

        var items = service.myAppointments(ME).items();

        assertThat(items.get(0).reschedulable()).isTrue();
        assertThat(items.get(0).rescheduleCount()).isEqualTo((short) 1);
        assertThat(items.get(1).reschedulable()).isFalse();
        assertThat(items.get(1).cancellable()).isTrue();
        assertThat(items.get(2).reschedulable()).isFalse();
    }

    // ---------- Hỗ trợ ----------

    private void assertUnchanged() {
        assertThat(a.getVisitDate()).isEqualTo(TOMORROW);
        assertThat(a.getDoctorId()).isIn(50L, null);
        assertThat(a.getRescheduleCount()).isIn((short) 0, (short) 2);
    }

    private static PatientRescheduleRequest req(LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId) {
        return new PatientRescheduleRequest(date, workShiftId, specialtyId, doctorUserId);
    }

    private static OffsetDateTime at(LocalDateTime t) {
        return t.atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime();
    }

    private static MyAppointmentView listView(Long id, short count, LocalDateTime start) {
        MyAppointmentView v = mock(MyAppointmentView.class);
        when(v.getId()).thenReturn(id);
        when(v.getStatus()).thenReturn("BOOKED");
        when(v.getOwned()).thenReturn(true);
        when(v.getPatientId()).thenReturn(44L);
        when(v.getVisitDate()).thenReturn(start.toLocalDate().toString());
        when(v.getStartAt()).thenReturn(at(start).toInstant());
        when(v.getWorkShiftStart()).thenReturn("07:00");
        when(v.getRescheduleCount()).thenReturn(count);
        return v;
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }
}
