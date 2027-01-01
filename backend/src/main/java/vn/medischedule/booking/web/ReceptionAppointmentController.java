package vn.medischedule.booking.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.booking.dto.AppointmentDtos.AppointmentRow;
import vn.medischedule.booking.dto.AppointmentDtos.CancelRequest;
import vn.medischedule.booking.dto.AppointmentDtos.CheckInRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ConfirmAppointmentRequest;
import vn.medischedule.booking.dto.AppointmentDtos.DoctorQueueCard;
import vn.medischedule.booking.dto.AppointmentDtos.ReassignRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ReorderQueueRequest;
import vn.medischedule.booking.dto.AppointmentDtos.ShiftDoctorLoad;
import vn.medischedule.booking.dto.AppointmentDtos.SlotGrid;
import vn.medischedule.booking.dto.AppointmentDtos.StaffBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.StaffRescheduleRequest;
import vn.medischedule.booking.dto.AppointmentDtos.WalkInRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.RejectDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.ScheduleDoctorRequest;
import vn.medischedule.booking.dto.DoctorRequestDtos.StaffDoctorRequestRow;
import vn.medischedule.booking.service.AppointmentService;
import vn.medischedule.booking.service.DoctorRequestService;
import vn.medischedule.patient.dto.PatientDtos.PatientAccountCreated;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.dto.PatientDtos.ReceptionPatientRequest;
import vn.medischedule.patient.service.PatientService;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.HandleUnavailableRequest;
import vn.medischedule.schedule.dto.DoctorScheduleDtos.ShiftRequestItem;
import vn.medischedule.schedule.service.DoctorScheduleService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * API khu Lễ tân và Lịch hẹn cho ADMIN và RECEPTIONIST. Không đặt dưới /api/admin vì SecurityConfig khóa prefix đó cho ADMIN.
 */
@RestController
@RequestMapping("/api/reception")
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
@RequiredArgsConstructor
public class ReceptionAppointmentController {

    private final AppointmentService service;
    private final DoctorRequestService doctorRequests;
    private final PatientService patients;
    private final DoctorScheduleService doctorSchedule;

    @GetMapping("/appointments")
    public Page<AppointmentRow> list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                     @RequestParam(required = false) Long workShiftId,
                                     @RequestParam(required = false) Long doctorUserId,
                                     @RequestParam(required = false) String status,
                                     @RequestParam(required = false) Boolean confirmed,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        return service.list(from, to, workShiftId, doctorUserId, status, confirmed, q, page, size);
    }

    @PostMapping("/appointments/{id}/confirm")
    public AppointmentRow confirm(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                  @Valid @RequestBody(required = false) ConfirmAppointmentRequest req) {
        return service.confirm(id, me.id(), req);
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentRow create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody StaffBookingRequest req) {
        return service.createByStaff(me.id(), req);
    }

    @PostMapping("/appointments/{id}/check-in")
    public AppointmentRow checkIn(@PathVariable Long id, @Valid @RequestBody(required = false) CheckInRequest req) {
        return service.checkIn(id, req);
    }

    @PostMapping("/walk-in")
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentRow walkIn(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody WalkInRequest req) {
        return service.walkIn(me.id(), req);
    }

    @PostMapping("/appointments/{id}/no-show")
    public AppointmentRow markNoShow(@PathVariable Long id) {
        return service.markNoShow(id);
    }

    @PostMapping("/appointments/{id}/cancel")
    public AppointmentRow cancel(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                 @Valid @RequestBody CancelRequest req) {
        return service.cancel(id, req, me.id());
    }

    @PostMapping("/appointments/{id}/reschedule")
    public AppointmentRow reschedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                     @Valid @RequestBody StaffRescheduleRequest req) {
        return service.rescheduleByStaff(id, req, me.id());
    }

    @PostMapping("/appointments/{id}/reassign")
    public AppointmentRow reassign(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                   @Valid @RequestBody ReassignRequest req) {
        return service.reassignDoctor(id, req, me.id());
    }

    @PostMapping("/appointments/{id}/reorder-queue")
    public AppointmentRow reorderQueue(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                       @Valid @RequestBody ReorderQueueRequest req) {
        return service.reorderQueue(id, req, me.id());
    }

    @GetMapping("/slots")
    public SlotGrid slots(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          @RequestParam Long workShiftId,
                          @RequestParam Long doctorUserId,
                          @RequestParam(defaultValue = "false") boolean includeCurrent) {
        return service.slots(date, workShiftId, doctorUserId, includeCurrent);
    }

    @GetMapping("/shift-doctors")
    public List<ShiftDoctorLoad> shiftDoctors(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam Long workShiftId,
            @RequestParam(required = false) Long specialtyId) {
        return service.shiftDoctors(date, workShiftId, specialtyId);
    }

    @GetMapping("/queue")
    public List<DoctorQueueCard> queue(@RequestParam(required = false) Long workShiftId,
                                       @RequestParam(required = false) Long specialtyId) {
        return service.queue(workShiftId, specialtyId);
    }

    @GetMapping("/patients")
    public List<PatientLite> patients(@RequestParam String phone) {
        return patients.findByPhone(phone);
    }

    @GetMapping("/patients/search")
    public Page<PatientLite> searchPatients(@RequestParam(required = false) String q,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return patients.searchForReception(q, page, size);
    }

    @PostMapping("/patients")
    @ResponseStatus(HttpStatus.CREATED)
    public PatientLite createPatient(@Valid @RequestBody ReceptionPatientRequest req) {
        return patients.createAtReceptionFull(req);
    }

    @GetMapping("/patients/{id}")
    public PatientLite getPatient(@PathVariable Long id) {
        return patients.getForReception(id);
    }

    @PutMapping("/patients/{id}")
    public PatientLite updatePatient(@PathVariable Long id, @Valid @RequestBody ReceptionPatientRequest req) {
        return patients.updateAtReception(id, req);
    }

    @PostMapping("/patients/{id}/account")
    @ResponseStatus(HttpStatus.CREATED)
    public PatientAccountCreated createPatientAccount(@PathVariable Long id) {
        return patients.createAccountForPatient(id);
    }

    @PostMapping("/patients/{id}/account/reset-password")
    public PatientAccountCreated resetPatientAccountPassword(@PathVariable Long id) {
        return patients.resetPasswordForPatient(id);
    }

    @GetMapping("/patients/{id}/appointments")
    public Page<AppointmentRow> patientAppointments(@PathVariable Long id,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "10") int size) {
        return service.listByPatient(id, page, size);
    }

    @GetMapping("/doctor-requests")
    public Page<StaffDoctorRequestRow> listDoctorRequests(@RequestParam(required = false) String status,
                                                          @RequestParam(required = false) String q,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return doctorRequests.listForStaff(status, q, page, size);
    }

    @GetMapping("/doctor-requests/pending-count")
    public Map<String, Long> pendingDoctorRequestsCount() {
        return Map.of("count", doctorRequests.pendingCount());
    }

    @PostMapping("/doctor-requests/{id}/schedule")
    @ResponseStatus(HttpStatus.CREATED)
    public StaffDoctorRequestRow scheduleDoctorRequest(@AuthenticationPrincipal AuthUser me,
                                                       @PathVariable Long id,
                                                       @Valid @RequestBody ScheduleDoctorRequest req) {
        return doctorRequests.scheduleByStaff(me.id(), id, req);
    }

    @PostMapping("/doctor-requests/{id}/reject")
    public StaffDoctorRequestRow rejectDoctorRequest(@AuthenticationPrincipal AuthUser me,
                                                     @PathVariable Long id,
                                                     @Valid @RequestBody RejectDoctorRequest req) {
        return doctorRequests.rejectByStaff(me.id(), id, req);
    }

    // ---------- Điều phối khi Bác sĩ báo bận đột xuất (R3 — D4) ----------

    @GetMapping("/shift-alerts/pending-count")
    public Map<String, Long> pendingShiftAlertsCount() {
        return Map.of("count", doctorSchedule.pendingUnavailableCount());
    }

    @GetMapping("/shift-alerts")
    public List<ShiftRequestItem> listShiftAlerts(@RequestParam(required = false) String status) {
        return doctorSchedule.listUnavailableAlerts(status);
    }

    @GetMapping("/shift-alerts/{id}/appointments")
    public List<AppointmentRow> listShiftAlertAppointments(@PathVariable Long id) {
        ShiftRequestItem alert = doctorSchedule.getUnavailableAlert(id);
        return service.listAffectedForShift(alert.doctorStaffId(), alert.workDate(), alert.workShiftId());
    }

    @PostMapping("/appointments/{id}/reassign-booked")
    public AppointmentRow reassignBookedOrCheckedIn(@PathVariable Long id, @Valid @RequestBody ReassignRequest req) {
        return service.reassignForUnavailableShift(id, req);
    }

    @PostMapping("/shift-alerts/{id}/handle")
    public ShiftRequestItem handleShiftAlert(@AuthenticationPrincipal AuthUser me,
                                             @PathVariable Long id,
                                             @Valid @RequestBody(required = false) HandleUnavailableRequest req) {
        return doctorSchedule.markUnavailableHandled(me.id(), id, req);
    }
}
