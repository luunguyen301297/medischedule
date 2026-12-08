package vn.medischedule.emr.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.aftercare.dto.CarePlanDtos.CarePlanRow;
import vn.medischedule.aftercare.dto.CarePlanDtos.CreateCarePlanRequest;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.emr.dto.DoctorEmrDtos.CreateLabOrderRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.DoctorSignedRecord;
import vn.medischedule.emr.dto.DoctorEmrDtos.LabResultRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.MedicalRecordView;
import vn.medischedule.emr.dto.DoctorEmrDtos.PatientEmrOverview;
import vn.medischedule.emr.dto.DoctorEmrDtos.SaveRecordRequest;
import vn.medischedule.emr.dto.DoctorEmrDtos.VisitWorkspace;
import vn.medischedule.emr.dto.EmrDtos.LabResult;
import vn.medischedule.emr.service.DoctorEmrService;
import vn.medischedule.emr.service.EmrService;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;

import java.util.List;

/** Khám bệnh, chỉ định cận lâm sàng, kế hoạch mạn tính (D1) và tra cứu EMR (D5) dành cho Bác sĩ. */
@RestController
@RequestMapping("/api/doctor")
@PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")
@RequiredArgsConstructor
public class DoctorEmrController {

    private final DoctorEmrService emr;

    @GetMapping("/visits/{appointmentId}")
    public VisitWorkspace visit(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return emr.visitWorkspace(me.id(), appointmentId);
    }

    @PutMapping("/visits/{appointmentId}/record")
    public MedicalRecordView saveRecord(@AuthenticationPrincipal AuthUser me,
                                        @PathVariable Long appointmentId,
                                        @Valid @RequestBody SaveRecordRequest req) {
        return emr.saveRecordDraft(me.id(), appointmentId, req);
    }

    @PostMapping("/visits/{appointmentId}/complete")
    public MedicalRecordView complete(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return emr.completeAndSign(me.id(), appointmentId);
    }

    @GetMapping("/lab-services")
    public List<ServiceResponse> labServices(@AuthenticationPrincipal AuthUser me) {
        return emr.labServices(me.id());
    }

    @PostMapping("/visits/{appointmentId}/lab-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public List<LabResult> createLabOrder(@AuthenticationPrincipal AuthUser me,
                                          @PathVariable Long appointmentId,
                                          @Valid @RequestBody CreateLabOrderRequest req) {
        return emr.createLabOrder(me.id(), appointmentId, req);
    }

    @DeleteMapping("/lab-orders/{id}")
    public List<LabResult> cancelLabOrder(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return emr.cancelLabOrder(me.id(), id);
    }

    @PutMapping("/lab-orders/{id}/result")
    public List<LabResult> recordLabResult(@AuthenticationPrincipal AuthUser me,
                                           @PathVariable Long id,
                                           @Valid @RequestBody LabResultRequest req) {
        return emr.recordLabResult(me.id(), id, req);
    }

    @PostMapping(value = "/lab-orders/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<LabResult> uploadLabFile(@AuthenticationPrincipal AuthUser me,
                                         @PathVariable Long id,
                                         @RequestParam("file") MultipartFile file) {
        return emr.uploadLabFile(me.id(), id, file);
    }

    @GetMapping("/lab-orders/{id}/file")
    public ResponseEntity<byte[]> labFile(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        EmrService.LabFile file = emr.labFile(me.id(), id);
        ContentDisposition cd = (file.inline() ? ContentDisposition.inline() : ContentDisposition.attachment()).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())
                .cacheControl(CacheControl.noStore())
                .body(file.bytes());
    }

    @PostMapping("/patients/{patientId}/care-plans")
    @ResponseStatus(HttpStatus.CREATED)
    public CarePlanRow createCarePlan(@AuthenticationPrincipal AuthUser me,
                                      @PathVariable Long patientId,
                                      @Valid @RequestBody CreateCarePlanRequest req) {
        return emr.createCarePlan(me.id(), patientId, req);
    }

    @GetMapping("/emr/patients")
    public List<PatientProfile> searchPatients(@AuthenticationPrincipal AuthUser me,
                                               @RequestParam(required = false) String q) {
        return emr.searchPatients(me.id(), q);
    }

    @GetMapping("/emr/patients/{patientId}")
    public PatientEmrOverview patientEmr(@AuthenticationPrincipal AuthUser me, @PathVariable Long patientId) {
        return emr.patientEmr(me.id(), patientId);
    }

    @GetMapping("/emr/records/{appointmentId}")
    public DoctorSignedRecord recordDetail(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return emr.recordDetail(me.id(), appointmentId);
    }

    @PostMapping("/emr/records/{appointmentId}/export")
    public DoctorSignedRecord exportRecord(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return emr.exportRecord(me.id(), appointmentId);
    }
}
