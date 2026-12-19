package vn.medischedule.pharmacy.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderItem;
import vn.medischedule.pharmacy.dto.MedicationReminderDtos.ReminderRequest;
import vn.medischedule.pharmacy.service.MedicationReminderService;

import java.util.List;

@RestController
@RequestMapping("/api/patient/medication-reminders")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class PatientMedicationReminderController {
    private final MedicationReminderService service;

    @GetMapping
    public List<ReminderItem> list(@AuthenticationPrincipal AuthUser me) {
        return service.list(me.id());
    }

    @PutMapping("/{prescriptionItemId}")
    public ReminderItem put(@AuthenticationPrincipal AuthUser me,
                            @PathVariable Long prescriptionItemId,
                            @Valid @RequestBody ReminderRequest req) {
        return service.put(me.id(), prescriptionItemId, req);
    }
}
