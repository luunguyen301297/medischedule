package vn.medischedule.booking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.AppointmentDtos.MyAppointment;
import vn.medischedule.booking.dto.AppointmentDtos.MyAppointments;
import vn.medischedule.booking.dto.AppointmentDtos.MyPerson;
import vn.medischedule.booking.dto.AppointmentDtos.PatientCancelRequest;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.MyAppointmentView;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;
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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Khu bệnh nhân "Lịch hẹn của tôi": danh sách, hạn hủy, tự hủy (TL Action Item 3, 4, 6). Không Spring, không DB.
 * Bây giờ = 28/11/2026 09:00 giờ VN; tài khoản 20 sở hữu hồ sơ 44; hồ sơ 99 không thuộc tài khoản.
 */
class PatientAppointmentServiceTest {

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
    static final LocalDateTime NOW = TODAY.atTime(9, 0);
    static final Long ME = 20L;
    WorkShiftResponse afternoon = new WorkShiftResponse(2L, "Chiều", LocalTime.of(13, 0), LocalTime.of(17, 0), "#000000", true);

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(NOW.atZone(AppointmentService.CLINIC_ZONE).toInstant(), AppointmentService.CLINIC_ZONE);
        when(settings.intValue(eq(AppointmentService.CANCEL_BEFORE_KEY), anyInt())).thenReturn(2);
        when(schedule.shiftInfo(2L)).thenReturn(afternoon);
        when(patients.isOwnedBy(44L, ME)).thenReturn(true);
        MyAppointmentView cancelled = view(1L, "CANCELLED", true, null, null, false);
        when(appointments.findMyRow(eq(ME), anyLong())).thenReturn(Optional.of(cancelled));
        // Huỷ xong service đọc lại lịch để báo lễ tân
        AppointmentRepository.AppointmentRowView row = mock(AppointmentRepository.AppointmentRowView.class);
        when(row.getVisitDate()).thenReturn(TODAY.toString());
        when(appointments.findRow(anyLong())).thenReturn(Optional.of(row));
    }

    // ---------- Bác sĩ từng khám (trợ lý AI) ----------

    @Test
    void pastDoctorsOfReadsOnlyDoneVisitsOfOwnProfileKeepingLatestDate() {
        var mine = mock(vn.medischedule.patient.dto.PatientDtos.PatientProfile.class);
        when(patients.ownedBy(ME)).thenReturn(Optional.empty());
        assertThat(service.pastDoctorsOf(ME)).isEmpty();

        // record không mock được thuộc tính trước khi stub
        when(mine.id()).thenReturn(44L);
        when(patients.ownedBy(ME)).thenReturn(Optional.of(mine));
        when(appointments.findDoneIdsByPatientIdOrderByVisitDateDescIdDesc(44L)).thenReturn(List.of(3L, 2L));
        Appointment older = booked(44L, null);
        older.setDoctorId(7L);
        older.setVisitDate(TODAY.minusDays(30));
        Appointment newer = booked(44L, null);
        newer.setDoctorId(7L);
        newer.setVisitDate(TODAY.minusDays(3));
        when(appointments.findAllById(List.of(3L, 2L))).thenReturn(List.of(newer, older));
        when(catalog.bookingDoctorsByUser()).thenReturn(java.util.Map.of(
                10L, new vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo(7L, 10L, "An", 1L, "Nội", 15, 1L, "P1"),
                11L, new vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo(8L, 11L, "Bình", 1L, "Nội", 15, 1L, "P1")));

        assertThat(service.pastDoctorsOf(ME)).containsExactly(
                new vn.medischedule.booking.dto.AppointmentDtos.PastDoctor(10L, "An", 1L, "Nội", TODAY.minusDays(3)));
    }

    // ---------- Hạn hủy (một hàm duy nhất) ----------

    @Test
    void deadlineIsStartMinusHoursOrShiftStartWhenUnassigned() {
        OffsetDateTime start = at(TODAY.atTime(11, 0));
        assertThat(AppointmentService.cancelDeadline(TODAY, start, LocalTime.of(7, 0), 2)).isEqualTo(at(TODAY.atTime(9, 0)));
        // Chưa xếp giờ: mốc = đầu buổi của ngày khám (GĐ-04)
        assertThat(AppointmentService.cancelDeadline(TODAY, null, LocalTime.of(13, 0), 2)).isEqualTo(at(TODAY.atTime(11, 0)));
        assertThat(AppointmentService.cancelDeadline(TODAY, null, null, 2)).isNull();
    }

    @Test
    void cancelExactlyAtDeadlineIsAllowed() {
        Appointment a = booked(44L, at(TODAY.atTime(11, 0))); // hạn = 09:00 = bây giờ
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        MyAppointment res = service.cancelByPatient(ME, 1L, new PatientCancelRequest("  Bận việc đột xuất "));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CANCELLED);
        assertThat(a.getCancelReason()).isEqualTo("Bận việc đột xuất");
        assertThat(a.getCancelledAt()).isEqualTo(at(NOW));
        verify(appointments).flush();
        assertThat(res.status()).isEqualTo("CANCELLED");
    }

    @Test
    void cancelOneMinuteAfterDeadlineIsTooLate() {
        Appointment a = booked(44L, at(TODAY.atTime(10, 59))); // hạn 08:59 < 09:00
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.cancelByPatient(ME, 1L, new PatientCancelRequest("x")))
                .isInstanceOf(ApiException.class)
                .extracting("code", "message")
                .containsExactly("CANCEL_TOO_LATE", "Chỉ hủy được trước giờ hẹn 2 giờ. Vui lòng gọi phòng khám.");
        assertThat(a.getStatus()).isEqualTo(Appointment.Status.BOOKED);
    }

    @Test
    void unassignedAppointmentUsesShiftStart() {
        // Buổi chiều 13:00 → hạn 11:00, bây giờ 09:00 → hủy được
        Appointment a = booked(44L, null);
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        service.cancelByPatient(ME, 1L, new PatientCancelRequest("Đã khỏi bệnh"));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CANCELLED);
        verify(schedule).shiftInfo(2L);
    }

    @Test
    void legacyAppointmentWithoutTimeOrShiftIsTooLateNot500() {
        // Lịch cũ: start_at và work_shift_id đều NULL → không tính được hạn → 409, không gọi shiftInfo(null)
        Appointment a = booked(44L, null);
        a.setWorkShiftId(null);
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        assertCode(() -> service.cancelByPatient(ME, 1L, new PatientCancelRequest("x")), "CANCEL_TOO_LATE");
        verify(schedule, never()).shiftInfo(any());
        assertThat(a.getStatus()).isEqualTo(Appointment.Status.BOOKED);

        // Danh sách: dòng thiếu buổi thì không hủy được, cũng không gọi shiftInfo
        MyAppointmentView legacy = view(1L, "BOOKED", true, null, null, false);
        when(legacy.getWorkShiftStart()).thenReturn(null);
        when(appointments.findMyRows(any(), any())).thenReturn(List.of(legacy));
        MyAppointment item = service.myAppointments(ME).items().get(0);
        assertThat(item.cancellable()).isFalse();
        assertThat(item.cancelDeadline()).isNull();
        verify(schedule, never()).shiftInfo(any());
    }

    @Test
    void missingSettingFallsBackToTwoHours() {
        when(settings.intValue(eq(AppointmentService.CANCEL_BEFORE_KEY), anyInt())).thenAnswer(i -> i.getArgument(1));
        Appointment a = booked(44L, at(TODAY.atTime(10, 30))); // hạn 08:30 với mặc định 2 giờ
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        assertCode(() -> service.cancelByPatient(ME, 1L, new PatientCancelRequest("x")), "CANCEL_TOO_LATE");
        verify(settings).intValue(AppointmentService.CANCEL_BEFORE_KEY, 2);
    }

    // ---------- Thứ tự kiểm: khóa → phạm vi → trạng thái → hạn ----------

    @Test
    void notFoundWhenMissing() {
        when(appointments.lockById(9L)).thenReturn(Optional.empty());
        assertCode(() -> service.cancelByPatient(ME, 9L, new PatientCancelRequest("x")), "APPOINTMENT_NOT_FOUND");
    }

    @Test
    void otherAccountsAppointmentIsNotFoundEvenWhenNotCancellable() {
        // Lịch của tài khoản khác đã check-in: phải 404 (phạm vi) chứ không 409 (trạng thái) — không lộ tồn tại
        Appointment a = booked(99L, at(TODAY.atTime(15, 0)));
        a.setStatus(Appointment.Status.CHECKED_IN);
        a.setBookedByUserId(21L);
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        assertCode(() -> service.cancelByPatient(ME, 1L, new PatientCancelRequest("x")), "APPOINTMENT_NOT_FOUND");
        verify(appointments, never()).flush();
        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CHECKED_IN);
    }

    @Test
    void notBookedIsNotCancellableBeforeDeadlineCheck() {
        Appointment a = booked(44L, at(TODAY.atTime(9, 30))); // vừa quá hạn vừa đã check-in → báo trạng thái
        a.setStatus(Appointment.Status.CHECKED_IN);
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));
        assertCode(() -> service.cancelByPatient(ME, 1L, new PatientCancelRequest("x")), "NOT_CANCELLABLE");

        a.setStatus(Appointment.Status.CANCELLED); // lễ tân vừa hủy (AC-20)
        assertCode(() -> service.cancelByPatient(ME, 1L, new PatientCancelRequest("x")), "NOT_CANCELLABLE");
        verify(appointments, never()).flush();
    }

    @Test
    void bookedForSomeoneOutsideAccountCanBeCancelledByBooker() {
        Appointment a = booked(99L, at(TODAY.atTime(15, 0)));
        a.setBookedByUserId(ME);
        when(appointments.lockById(1L)).thenReturn(Optional.of(a));

        service.cancelByPatient(ME, 1L, new PatientCancelRequest("Muốn đổi ngày khác"));

        assertThat(a.getStatus()).isEqualTo(Appointment.Status.CANCELLED);
        verify(patients, never()).isOwnedBy(99L, ME); // đủ phạm vi qua bookedBy
    }

    // ---------- Danh sách ----------

    @Test
    void myAppointmentsMapsScopePersonKeyRecordAndCancellable() {
        when(patients.ownedBy(ME)).thenReturn(Optional.of(profile(44L, "Mẫu")));
        MyAppointmentView soon = view(1L, "BOOKED", true, TODAY.atTime(10, 30), null, false);      // hạn 08:30 → hết
        MyAppointmentView later = view(2L, "BOOKED", true, null, "13:00", false);                  // chưa xếp, hạn 11:00
        MyAppointmentView done = view(3L, "DONE", true, TODAY.minusDays(3).atTime(8, 0), null, true);
        MyAppointmentView forOther = view(4L, "DONE", false, TODAY.minusDays(2).atTime(8, 0), null, true);
        MyAppointmentView forOtherFuture = view(5L, "BOOKED", false, TODAY.plusDays(2).atTime(8, 0), null, false);
        for (MyAppointmentView v : List.of(forOther, forOtherFuture)) {
            when(v.getPatientId()).thenReturn(99L);
            when(v.getPatientName()).thenReturn("Lê Hộ");
        }
        // Đặt hộ không SĐT: chưa có hồ sơ, gộp theo họ tên chuẩn hoá (khoảng trắng, hoa/thường)
        MyAppointmentView noProfile = view(6L, "BOOKED", false, TODAY.plusDays(3).atTime(8, 0), null, false);
        MyAppointmentView noProfile2 = view(7L, "CANCELLED", false, TODAY.plusDays(4).atTime(8, 0), null, false);
        when(noProfile.getPatientId()).thenReturn(null);
        when(noProfile.getPatientName()).thenReturn("  Trần   Văn An ");
        when(noProfile2.getPatientId()).thenReturn(null);
        when(noProfile2.getPatientName()).thenReturn("TRẦN VĂN AN");
        when(appointments.findMyRows(ME, TODAY.minusMonths(24)))
                .thenReturn(List.of(soon, later, done, forOther, forOtherFuture, noProfile, noProfile2));

        MyAppointments res = service.myAppointments(ME);

        verify(appointments).findMyRows(ME, TODAY.minusMonths(24)); // chỉ phạm vi của tài khoản đang đăng nhập
        assertThat(res.cancelBeforeHours()).isEqualTo(2);
        assertThat(res.people()).extracting(MyPerson::key, MyPerson::fullName, MyPerson::forSelf)
                .containsExactly(tuple("self", "Mẫu", true), tuple("p:99", "Lê Hộ", false),
                        tuple("n:trần văn an", "  Trần   Văn An ", false));
        List<MyAppointment> items = res.items();
        assertThat(items.get(0).forSelf()).isTrue();
        assertThat(items.get(0).personKey()).isEqualTo("self");
        assertThat(items.get(0).cancellable()).isFalse();
        assertThat(items.get(0).cancelDeadline()).isEqualTo(at(TODAY.atTime(8, 30)));
        assertThat(items.get(1).cancellable()).isTrue();
        assertThat(items.get(1).cancelDeadline()).isEqualTo(at(TODAY.atTime(11, 0)));
        assertThat(items.get(2).hasRecord()).isTrue();
        assertThat(items.get(2).cancellable()).isFalse();
        assertThat(items.get(2).cancelDeadline()).isNull();
        // Người được đặt hộ: không xem bệnh án (AC-10), forSelf=false, vẫn hủy được lịch sắp tới
        assertThat(items.get(3).forSelf()).isFalse();
        assertThat(items.get(3).personKey()).isEqualTo("p:99");
        assertThat(items.get(3).hasRecord()).isFalse();
        assertThat(items.get(4).cancellable()).isTrue();
        // Lịch chưa có hồ sơ: patientId null, khóa theo tên, hủy được
        assertThat(items.get(5).patientId()).isNull();
        assertThat(items.get(5).forSelf()).isFalse();
        assertThat(items.get(5).personKey()).isEqualTo("n:trần văn an");
        assertThat(items.get(5).cancellable()).isTrue();
        assertThat(items.get(6).personKey()).isEqualTo("n:trần văn an");
    }

    @Test
    void personKeyBySelfProfileOrNormalizedName() {
        assertThat(AppointmentService.personKey(true, 44L, "Mẫu")).isEqualTo("self");
        assertThat(AppointmentService.personKey(false, 99L, "Lê Hộ")).isEqualTo("p:99");
        assertThat(AppointmentService.personKey(false, null, " Nguyễn  THỊ Bé ")).isEqualTo("n:nguyễn thị bé");
    }

    @Test
    void emptyAccountHasNoPeopleNoItems() {
        when(appointments.findMyRows(any(), any())).thenReturn(List.of());
        MyAppointments res = service.myAppointments(ME);
        assertThat(res.people()).isEmpty();
        assertThat(res.items()).isEmpty();
    }

    // ---------- Hỗ trợ ----------

    private static OffsetDateTime at(LocalDateTime t) {
        return t.atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime();
    }

    private static Appointment booked(Long patientId, OffsetDateTime startAt) {
        Appointment a = new Appointment();
        a.setId(1L);
        a.setPatientId(patientId);
        a.setVisitDate(startAt == null ? TODAY : startAt.toLocalDate());
        a.setWorkShiftId(2L);
        a.setStartAt(startAt);
        a.setStatus(Appointment.Status.BOOKED);
        return a;
    }

    private static MyAppointmentView view(Long id, String status, boolean owned, LocalDateTime start, String shiftStart,
                                          boolean hasRecord) {
        MyAppointmentView v = mock(MyAppointmentView.class);
        when(v.getId()).thenReturn(id);
        when(v.getStatus()).thenReturn(status);
        when(v.getOwned()).thenReturn(owned);
        when(v.getHasRecord()).thenReturn(hasRecord);
        when(v.getPatientId()).thenReturn(44L);
        when(v.getPatientName()).thenReturn("Mẫu");
        LocalDate date = start == null ? TODAY : start.toLocalDate();
        when(v.getVisitDate()).thenReturn(date.toString());
        when(v.getStartAt()).thenReturn(start == null ? null : at(start).toInstant());
        when(v.getWorkShiftStart()).thenReturn(shiftStart == null ? "07:00" : shiftStart);
        return v;
    }

    private static PatientProfile profile(Long id, String name) {
        return new PatientProfile(id, "BN" + id, name, null, null, null, "0912000111", null, null, null, null,
                null, "APP", null, null);
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }
}
