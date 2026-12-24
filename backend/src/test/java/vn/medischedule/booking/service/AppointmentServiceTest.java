package vn.medischedule.booking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.auth.dto.AuthDtos.UserResponse;
import vn.medischedule.booking.dto.AppointmentDtos.BookingFor;
import vn.medischedule.booking.dto.AppointmentDtos.CancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.GuestBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.NewPatient;
import vn.medischedule.booking.dto.AppointmentDtos.PatientBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.Slot;
import vn.medischedule.booking.dto.AppointmentDtos.StaffBookingRequest;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.AppointmentRowView;
import vn.medischedule.clinic.dto.ClinicDtos.BookingDoctorInfo;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Unit test (không Spring, không DB): lưới giờ, đặt hộ, hủy lịch. Hôm nay = 28/11/2026 09:10 giờ VN. */
class AppointmentServiceTest {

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
    static final String PHONE = "0912000111";
    WorkShiftResponse morning = new WorkShiftResponse(1L, "Sáng", LocalTime.of(7, 0), LocalTime.of(11, 30), "#000000", true);
    BookingDoctorInfo doctor = new BookingDoctorInfo(50L, 100L, "BS A", 3L, "Nhi", 15, 13L, "P101");
    ClinicShift saved = new ClinicShift(900L, 13L, LocalTime.of(7, 0), LocalTime.of(11, 30), 15, 18);

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(ZonedDateTime.of(TODAY, LocalTime.of(9, 10), AppointmentService.CLINIC_ZONE).toInstant(),
                AppointmentService.CLINIC_ZONE);
        when(schedule.activeShift(1L)).thenReturn(morning);
        when(catalog.bookingDoctor(100L)).thenReturn(doctor);
        when(schedule.isAssigned(any(), eq(1L), eq(100L))).thenReturn(true);
        when(schedule.findClinicShift(anyLong(), any(), anyLong())).thenReturn(Optional.empty());
        when(schedule.lockOrCreateClinicShift(anyLong(), any(), any(), anyLong(), anyInt())).thenReturn(saved);
        when(appointments.findTakenStartAt(anyLong(), any(), any())).thenReturn(List.of());
        when(settings.intValue(eq(AppointmentService.MAX_PENDING_KEY), anyInt())).thenReturn(2);
        when(appointments.saveAndFlush(any())).thenAnswer(i -> {
            Appointment a = i.getArgument(0);
            a.setId(1L);
            return a;
        });
        AppointmentRowView view = mock(AppointmentRowView.class);
        when(view.getVisitDate()).thenReturn(TODAY.plusDays(1).toString());
        when(appointments.findRow(1L)).thenReturn(Optional.of(view));
    }

    @Test
    void slotGridForPlannedShiftHidesPastAndMarksTaken() {
        when(appointments.findTakenStartAt(eq(50L), any(), any()))
                .thenReturn(List.of(TODAY.atTime(9, 30).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime()));

        var grid = service.slots(TODAY, 1L, 100L);

        assertThat(grid.slotMinutes()).isEqualTo(15);
        assertThat(grid.roomName()).isEqualTo("P101");
        // 07:00 … 11:15 là 18 slot; đã qua 09:10 nên bắt đầu từ 09:15
        assertThat(grid.slots()).first().extracting(Slot::time).isEqualTo(LocalTime.of(9, 15));
        assertThat(grid.slots()).last().extracting(Slot::time).isEqualTo(LocalTime.of(11, 15));
        assertThat(grid.slots()).filteredOn(s -> !s.available()).extracting(Slot::time).containsExactly(LocalTime.of(9, 30));
    }

    @Test
    void savedShiftKeepsItsOwnSlotLength() {
        when(schedule.findClinicShift(50L, TODAY.plusDays(1), 1L))
                .thenReturn(Optional.of(new ClinicShift(900L, 13L, LocalTime.of(7, 0), LocalTime.of(11, 30), 30, 9)));

        var grid = service.slots(TODAY.plusDays(1), 1L, 100L);

        assertThat(grid.slotMinutes()).isEqualTo(30);
        assertThat(grid.slots()).hasSize(9).first().extracting(Slot::time).isEqualTo(LocalTime.of(7, 0));
    }

    @Test
    void doctorNotOnShiftIsRejected() {
        when(schedule.isAssigned(any(), eq(1L), eq(100L))).thenReturn(false);
        assertCode(() -> service.slots(TODAY, 1L, 100L), "NOT_ON_SHIFT");
    }

    @Test
    void dateOutsideSevenDaysIsRejected() {
        assertCode(() -> service.slots(TODAY.plusDays(7), 1L, 100L), "DATE_OUT_OF_RANGE");
        assertCode(() -> service.slots(TODAY.minusDays(1), 1L, 100L), "DATE_OUT_OF_RANGE");
    }

    @Test
    void createWithNewPatientSavesStaffBooking() {
        when(patients.findOrCreateAtReception("Nguyễn A", PHONE, null, "Nữ"))
                .thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, "Nữ", PHONE));

        service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 15), null,
                new NewPatient("Nguyễn A", null, "Nữ")));

        verify(appointments).lockPhone(PHONE);
        verify(appointments).saveAndFlush(argThat(a -> a.getPatientId() == 77L && a.getShiftId() == 900L
                && a.getDoctorId() == 50L && a.getChannel() == Appointment.Channel.STAFF
                && a.getStatus() == Appointment.Status.BOOKED && a.getCreatedByUserId() == 5L
                && a.getBookerPhone().equals(PHONE) && a.getBookingCode().matches("^[A-HJ-NP-Z2-9]{8}$")
                && a.getStartAt().toLocalTime().equals(LocalTime.of(7, 15))));
    }

    @Test
    void createWithExistingPatientChecksPhone() {
        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, null, "0988000000"));
        assertCode(() -> service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 15), 77L, null)),
                "PATIENT_PHONE_MISMATCH");
        verify(appointments, never()).saveAndFlush(any());
    }

    @Test
    void timeOffGridOrPastIsRejected() {
        assertCode(() -> service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 10), 77L, null)),
                "SLOT_INVALID");
        assertCode(() -> service.createByStaff(5L, request(TODAY, LocalTime.of(9, 0), 77L, null)), "SLOT_INVALID");
    }

    @Test
    void tooManyPendingForPhoneIsRejected() {
        when(appointments.countPendingOn(eq(PHONE), any())).thenReturn(2L);
        assertCode(() -> service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 15), 77L, null)),
                "TOO_MANY_PENDING");
        verify(patients, never()).findOrCreateAtReception(anyString(), anyString(), any(), any());
    }

    @Test
    void unassignedBookingHasNoDoctorShiftOrTime() {
        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, null, PHONE));
        when(catalog.activeSpecialtyOptions()).thenReturn(List.of(new SpecialtyOption(3L, "Nhi")));

        service.createByStaff(5L, unassigned(TODAY.plusDays(1), 3L));

        verify(schedule, never()).lockOrCreateClinicShift(anyLong(), any(), any(), anyLong(), anyInt());
        verify(catalog, never()).bookingDoctor(any());
        verify(appointments).saveAndFlush(argThat(a -> a.getDoctorId() == null && a.getShiftId() == null
                && a.getStartAt() == null && !a.isDesignated() && a.getSpecialtyId() == 3L
                && a.getDesignationFee().signum() == 0
                && a.getVisitDate().equals(TODAY.plusDays(1)) && a.getWorkShiftId() == 1L));
    }

    @Test
    void unassignedBookingChecksShiftEndAndSpecialty() {
        WorkShiftResponse early = new WorkShiftResponse(1L, "Sớm", LocalTime.of(6, 0), LocalTime.of(9, 0), "#000000", true);
        when(schedule.activeShift(1L)).thenReturn(early);
        assertCode(() -> service.createByStaff(5L, unassigned(TODAY, null)), "SHIFT_ENDED");

        when(catalog.activeSpecialtyOptions()).thenReturn(List.of());
        assertCode(() -> service.createByStaff(5L, unassigned(TODAY.plusDays(1), 9L)), "SPECIALTY_INVALID");
    }

    @Test
    void designatedDoctorRequiresTimeAndIsMarked() {
        assertCode(() -> service.createByStaff(5L, request(TODAY.plusDays(1), null, 77L, null)), "SLOT_REQUIRED");

        when(patients.requireActive(77L)).thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, null, PHONE));
        when(prices.designationFee(3L)).thenReturn(BigDecimal.valueOf(100_000));
        service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 30), 77L, null));
        // Lễ tân đặt hộ theo bác sĩ khách chọn: phí chốt theo khoa bác sĩ (price-list AC-12)
        verify(appointments).saveAndFlush(argThat(a -> a.isDesignated() && a.getSpecialtyId() == 3L
                && a.getDesignationFee().compareTo(BigDecimal.valueOf(100_000)) == 0));
    }

    @Test
    void patientIsRequired() {
        assertCode(() -> service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 15), null, null)),
                "PATIENT_REQUIRED");
    }

    @Test
    void cancelOnlyBookedAppointments() {
        Appointment booked = new Appointment();
        when(appointments.lockById(1L)).thenReturn(Optional.of(booked));

        service.cancel(1L, new CancelRequest("  Khách bận  "));

        assertThat(booked.getStatus()).isEqualTo(Appointment.Status.CANCELLED);
        assertThat(booked.getCancelReason()).isEqualTo("Khách bận");
        assertThat(booked.getCancelledAt()).isNotNull();

        assertCode(() -> service.cancel(1L, new CancelRequest("lần hai")), "NOT_CANCELLABLE");
    }

    @Test
    void listRejectsTooLongRange() {
        assertCode(() -> service.list(TODAY, TODAY.plusDays(31), null, null, null, 0, 20), "RANGE_TOO_LONG");
    }

    @Test
    void listEscapesSearchAndUsesSentinels() {
        service.list(null, null, null, "booked", "50%_", 0, 500);

        verify(appointments).searchRows(any(), any(), eq(0L), eq("BOOKED"), eq("50%_"), eq("%50\\%\\_%"),
                eq("50\\%\\_%"), eq("50%_"), eq(AppointmentService.MAX_PAGE_SIZE), eq(0L));
    }

    // ---------- Đặt từ trang chủ (web-booking) ----------

    @Test
    void guestWithDoctorGetsEarliestFreeSlotSkippingTakenAndPast() {
        // Hôm nay 09:10: 09:15 đã có người → giờ trống sớm nhất 09:30 (AC-12)
        when(appointments.findTakenStartAt(eq(50L), any(), any()))
                .thenReturn(List.of(TODAY.atTime(9, 15).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime()));
        when(patients.findOrCreateGuest("Nguyễn A", PHONE))
                .thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, null, PHONE));

        service.createByGuest(new GuestBookingRequest(TODAY, 1L, null, 100L, "Nguyễn A", " " + PHONE + " ", "  ho, sốt  "));

        verify(appointments).lockPhone(PHONE);
        verify(appointments).saveAndFlush(argThat(a -> a.getChannel() == Appointment.Channel.GUEST
                && a.getCreatedByUserId() == null && a.getBookedByUserId() == null && a.getPatientId() == 77L && a.isDesignated()
                && a.getDoctorId() == 50L && a.getShiftId() == 900L
                && a.getStartAt().toLocalTime().equals(LocalTime.of(9, 30)) && "ho, sốt".equals(a.getSymptoms())));
    }

    @Test
    void guestWithDoctorKeepsChosenTime_rejectsTimeOutsideGrid() {
        when(patients.findOrCreateGuest("Nguyễn A", PHONE))
                .thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, null, PHONE));
        LocalDate day = TODAY.plusDays(1);

        service.createByGuest(new GuestBookingRequest(day, 1L, null, 100L, "Nguyễn A", PHONE, null, LocalTime.of(9, 0)));

        verify(appointments).saveAndFlush(argThat(a -> a.getStartAt().toLocalTime().equals(LocalTime.of(9, 0))));
        assertCode(() -> service.createByGuest(new GuestBookingRequest(day, 1L, null, 100L, "Nguyễn A", PHONE, null,
                LocalTime.of(9, 7))), "SLOT_INVALID");
    }

    @Test
    void guestWithDoctorFullIsRejected() {
        // Ca đủ số bệnh nhân tối đa
        when(appointments.countByShiftIdAndStatusNot(900L, Appointment.Status.CANCELLED)).thenReturn(18L);
        assertCode(() -> service.createByGuest(guest(TODAY.plusDays(1), 100L, null)), "DOCTOR_FULL");

        // Chưa đủ số tối đa nhưng hết giờ trống trong lưới
        when(appointments.countByShiftIdAndStatusNot(900L, Appointment.Status.CANCELLED)).thenReturn(0L);
        when(schedule.lockOrCreateClinicShift(anyLong(), any(), any(), anyLong(), anyInt()))
                .thenReturn(new ClinicShift(900L, 13L, LocalTime.of(7, 0), LocalTime.of(7, 30), 15, 2));
        when(appointments.findTakenStartAt(eq(50L), any(), any())).thenReturn(List.of(
                TODAY.plusDays(1).atTime(7, 0).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime(),
                TODAY.plusDays(1).atTime(7, 15).atZone(AppointmentService.CLINIC_ZONE).toOffsetDateTime()));
        assertCode(() -> service.createByGuest(guest(TODAY.plusDays(1), 100L, null)), "DOCTOR_FULL");

        verify(appointments, never()).saveAndFlush(any());
        verify(patients, never()).findOrCreateGuest(anyString(), anyString());
    }

    @Test
    void guestUnassignedStoresNoSymptomsWhenBlank() {
        when(patients.findOrCreateGuest("Nguyễn A", PHONE))
                .thenReturn(new PatientLite(77L, "BN000077", "Nguyễn A", null, null, PHONE));

        service.createByGuest(guest(TODAY.plusDays(1), null, "   "));

        verify(appointments).saveAndFlush(argThat(a -> a.getChannel() == Appointment.Channel.GUEST
                && a.getDoctorId() == null && a.getStartAt() == null && a.getSymptoms() == null));
    }

    @Test
    void pendingLimitIsPerVisitDateAndTellsSelfBookerWhatToDo() {
        LocalDate day = TODAY.plusDays(1);
        when(appointments.countPendingOn(PHONE, day)).thenReturn(2L);
        assertThatThrownBy(() -> service.createByGuest(guest(day, null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("2 lịch đang chờ khám ngày 29/11/2026")
                .hasMessageContaining("có thể gồm lịch phòng khám đặt hộ")
                .hasMessageContaining("chọn ngày khác");
        verify(appointments).countPendingOn(PHONE, day);
    }

    @Test
    void staffPendingLimitKeepsShortMessage() {
        when(appointments.countPendingOn(PHONE, TODAY.plusDays(1))).thenReturn(2L);
        assertThatThrownBy(() -> service.createByStaff(5L, request(TODAY.plusDays(1), LocalTime.of(7, 15), 77L, null)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Số điện thoại này đã có 2 lịch đang chờ khám ngày 29/11/2026.");
    }

    @Test
    void guestTooManyPendingCreatesNoProfile() {
        when(appointments.countPendingOn(eq(PHONE), any())).thenReturn(2L);
        assertCode(() -> service.createByGuest(guest(TODAY.plusDays(1), null, null)), "TOO_MANY_PENDING");
        verify(patients, never()).findOrCreateGuest(anyString(), anyString());
    }

    @Test
    void patientForSelfUsesAccountNameAndPhone() {
        when(auth.get(20L)).thenReturn(user("Trần B", PHONE));
        when(patients.findOrCreateSelf(20L, "Trần B", PHONE))
                .thenReturn(new PatientLite(44L, "BN000044", "Trần B", null, null, PHONE));

        service.createByPatient(20L, new PatientBookingRequest(TODAY.plusDays(1), 1L, null, null, null, null));

        verify(appointments).saveAndFlush(argThat(a -> a.getChannel() == Appointment.Channel.WEB
                && a.getPatientId() == 44L && a.getBookerPhone().equals(PHONE) && a.getCreatedByUserId() == null
                && Long.valueOf(20L).equals(a.getBookedByUserId())));
    }

    @Test
    void patientWithoutPhoneIsRejected() {
        when(auth.get(20L)).thenReturn(user("Trần B", " "));
        assertCode(() -> service.createByPatient(20L,
                new PatientBookingRequest(TODAY.plusDays(1), 1L, null, null, null, null)), "PHONE_REQUIRED");
        verify(appointments, never()).saveAndFlush(any());
    }

    @Test
    void patientForOtherUsesOtherPhoneForLimitAndProfile() {
        String other = "0988000222";
        when(patients.findOrCreateGuest("Lê C", other))
                .thenReturn(new PatientLite(55L, "BN000055", "Lê C", null, null, other));

        service.createByPatient(20L, new PatientBookingRequest(TODAY.plusDays(1), 1L, null, null, "đau đầu",
                new BookingFor("Lê C", other)));

        verify(auth, never()).get(any());
        verify(appointments).lockPhone(other);
        verify(appointments).countPendingOn(eq(other), any());
        verify(appointments).saveAndFlush(argThat(a -> a.getChannel() == Appointment.Channel.WEB
                && a.getPatientId() == 55L && a.getBookerPhone().equals(other) && "đau đầu".equals(a.getSymptoms())
                && Long.valueOf(20L).equals(a.getBookedByUserId())));
    }

    @Test
    void patientForOtherWithoutPhoneBooksWithoutProfileUsingAccountPhone() {
        // remove-patient-relatives: đặt hộ không SĐT → lịch chưa có hồ sơ, chỉ ghi họ tên, SĐT liên lạc = SĐT tài khoản
        when(auth.get(20L)).thenReturn(user("Trần B", PHONE));

        for (String blank : new String[]{null, "", "  "}) {
            service.createByPatient(20L, new PatientBookingRequest(TODAY.plusDays(1), 1L, null, null, null,
                    new BookingFor("  Bé Na ", blank)));
        }

        verify(appointments, org.mockito.Mockito.times(3)).saveAndFlush(argThat(a -> a.getPatientId() == null
                && "Bé Na".equals(a.getPatientName()) && PHONE.equals(a.getBookerPhone())
                && Long.valueOf(20L).equals(a.getBookedByUserId())));
        verify(appointments, org.mockito.Mockito.times(3)).lockPhone(PHONE);
        verify(patients, never()).findOrCreateGuest(anyString(), anyString());
        verify(patients, never()).findOrCreateSelf(any(), any(), any());
    }

    @Test
    void patientForOtherWithoutPhoneRequiresAccountPhone() {
        when(auth.get(20L)).thenReturn(user("Trần B", null));
        assertCode(() -> service.createByPatient(20L, new PatientBookingRequest(TODAY.plusDays(1), 1L, null, null, null,
                new BookingFor("Bé Na", ""))), "PHONE_REQUIRED");
        verify(appointments, never()).saveAndFlush(any());
    }

    private static GuestBookingRequest guest(LocalDate date, Long doctorUserId, String symptoms) {
        return new GuestBookingRequest(date, 1L, null, doctorUserId, "Nguyễn A", PHONE, symptoms);
    }

    private static UserResponse user(String name, String phone) {
        return new UserResponse(20L, "b@x.vn", "b", name, phone, "PATIENT", true, null, null);
    }

    private static StaffBookingRequest request(LocalDate date, LocalTime time, Long patientId, NewPatient np) {
        return new StaffBookingRequest(date, 1L, null, 100L, time, PHONE, patientId, np);
    }

    private static StaffBookingRequest unassigned(LocalDate date, Long specialtyId) {
        return new StaffBookingRequest(date, 1L, specialtyId, null, null, PHONE, 77L, null);
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }
}
