package vn.medischedule.pharmacy.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.DoctorPrescriptionView;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.HistoricalPrescription;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SavePrescriptionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SignPrescriptionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SubstituteApprovalItem;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SubstituteDecisionRequest;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.AiReview;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.DrugOption;
import vn.medischedule.pharmacy.service.DoctorPrescriptionService;

import java.util.List;

/** Kê đơn điện tử, kiểm tra dị ứng và duyệt thuốc thay thế cho Bác sĩ (D2). */
@RestController
@RequestMapping("/api/doctor")
@PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")
@RequiredArgsConstructor
public class DoctorPrescriptionController {

    private final DoctorPrescriptionService prescriptions;

    @GetMapping("/drugs")
    public List<DrugOption> drugs(@AuthenticationPrincipal AuthUser me,
                               @RequestParam(required = false) String q) {
        return prescriptions.listActiveDrugs(me.id(), q);
    }

    @PutMapping("/visits/{appointmentId}/prescription")
    public DoctorPrescriptionView saveDraft(@AuthenticationPrincipal AuthUser me,
                                            @PathVariable Long appointmentId,
                                            @Valid @RequestBody SavePrescriptionRequest req) {
        return prescriptions.saveDraft(me.id(), appointmentId, req);
    }

    @DeleteMapping("/visits/{appointmentId}/prescription")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearDraft(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        prescriptions.clearDraft(me.id(), appointmentId);
    }

    @GetMapping("/visits/{appointmentId}/prescriptions/history")
    public List<HistoricalPrescription> historyForCopy(@AuthenticationPrincipal AuthUser me,
                                                       @PathVariable Long appointmentId) {
        return prescriptions.historyForCopy(me.id(), appointmentId);
    }

    @PostMapping("/visits/{appointmentId}/prescription/copy/{sourcePrescriptionId}")
    public DoctorPrescriptionView copyOld(@AuthenticationPrincipal AuthUser me,
                                          @PathVariable Long appointmentId,
                                          @PathVariable Long sourcePrescriptionId) {
        return prescriptions.copyFromOld(me.id(), appointmentId, sourcePrescriptionId);
    }

    @PostMapping("/visits/{appointmentId}/prescription/sign")
    public DoctorPrescriptionView sign(@AuthenticationPrincipal AuthUser me,
                                       @PathVariable Long appointmentId,
                                       @Valid @RequestBody(required = false) SignPrescriptionRequest req) {
        return prescriptions.signPrescription(me.id(), appointmentId, req);
    }

    @GetMapping("/visits/{appointmentId}/prescription/review")
    public AiReview reviewStatus(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return prescriptions.reviewStatus(me.id(), appointmentId);
    }

    /** Yêu cầu AI soát lại đơn nháp. */
    @PostMapping("/visits/{appointmentId}/prescription/review")
    public DoctorPrescriptionView rerunReview(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return prescriptions.rerunReview(me.id(), appointmentId);
    }

    @GetMapping("/substitutions")
    public List<SubstituteApprovalItem> substitutions(@AuthenticationPrincipal AuthUser me,
                                                      @RequestParam(required = false) String status) {
        return prescriptions.substitutions(me.id(), status);
    }

    @PostMapping("/prescriptions/{prescriptionId}/items/{itemId}/substitute-decision")
    public SubstituteApprovalItem decideSubstitution(@AuthenticationPrincipal AuthUser me,
                                                     @PathVariable Long prescriptionId,
                                                     @PathVariable Long itemId,
                                                     @Valid @RequestBody SubstituteDecisionRequest req) {
        return prescriptions.decideSubstitution(me.id(), prescriptionId, itemId, req);
    }
}
