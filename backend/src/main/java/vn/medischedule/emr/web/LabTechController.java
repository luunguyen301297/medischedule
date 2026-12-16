package vn.medischedule.emr.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.emr.dto.DoctorEmrDtos.LabResultRequest;
import vn.medischedule.emr.dto.LabTechDtos.LabTechOrderRow;
import vn.medischedule.emr.service.LabTechService;
import vn.medischedule.storage.service.StorageService.StoredObject;

import java.time.LocalDate;
import java.util.List;

/** API khu Nhân viên xét nghiệm (LAB_TECH & ADMIN). */
@RestController
@RequestMapping("/api/lab")
@PreAuthorize("hasAnyRole('LAB_TECH', 'ADMIN')")
@RequiredArgsConstructor
public class LabTechController {

    private final LabTechService service;

    @GetMapping("/orders")
    public List<LabTechOrderRow> orders(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return service.listOrders(date, status, q);
    }

    @PostMapping("/orders/{id}/receive")
    public LabTechOrderRow receive(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return service.receiveOrder(me.id(), id);
    }

    @PutMapping("/orders/{id}/result")
    public LabTechOrderRow submitResult(@AuthenticationPrincipal AuthUser me,
                                        @PathVariable Long id,
                                        @Valid @RequestBody LabResultRequest req) {
        return service.submitResult(me.id(), id, req);
    }

    @PostMapping(value = "/orders/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public LabTechOrderRow uploadFile(@AuthenticationPrincipal AuthUser me,
                                      @PathVariable Long id,
                                      @RequestParam("file") MultipartFile file) {
        return service.uploadResultFile(me.id(), id, file);
    }

    @GetMapping("/orders/{id}/file")
    public ResponseEntity<byte[]> downloadFile(@PathVariable Long id) {
        StoredObject d = service.downloadFile(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .body(d.bytes());
    }
}
