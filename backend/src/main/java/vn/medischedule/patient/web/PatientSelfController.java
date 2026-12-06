package vn.medischedule.patient.web;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.dto.PatientDtos.SelfPatientRequest;
import vn.medischedule.patient.service.PatientService;

import java.util.List;

/** Khu bệnh nhân: hồ sơ của tài khoản đang đăng nhập (Lịch sử khám, tab Hồ sơ bệnh án — bệnh nhân tự sửa). */
@RestController
@RequestMapping("/api/patient/profiles")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class PatientSelfController {

    private final PatientService patients;

    @GetMapping
    public List<PatientProfile> list(@AuthenticationPrincipal AuthUser me) {
        return patients.byOwner(me.id());
    }

    /** Hồ sơ của tài khoản; chưa có → 204 (web hiện trạng thái trống). */
    @GetMapping("/me")
    public ResponseEntity<PatientProfile> mine(@AuthenticationPrincipal AuthUser me) {
        return patients.ownedBy(me.id()).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/me")
    public PatientProfile updateMine(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody SelfPatientRequest req) {
        return patients.updateMine(me.id(), req);
    }
}
