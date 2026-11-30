package vn.medischedule.emr.web;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.emr.dto.EmrDtos.PatientHistory;
import vn.medischedule.emr.dto.EmrDtos.RecordDetail;
import vn.medischedule.emr.dto.EmrDtos.RecordSummary;
import vn.medischedule.emr.service.EmrService;
import vn.medischedule.emr.service.EmrService.LabFile;

/**
 * Khu bệnh nhân: Lịch sử khám, Hồ sơ một lượt khám, file kết quả xét nghiệm. Chỉ đọc; người dùng lấy từ JWT.
 * Thiết kế: docs/design/patient-history-tech-design.md §2.4, §2.5
 */
@RestController
@RequestMapping("/api/patient/records")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class PatientRecordController {

    private final EmrService service;

    @GetMapping
    public PatientHistory history(@AuthenticationPrincipal AuthUser me) {
        return service.history(me.id());
    }

    /** Tổng hợp bệnh án của hồ sơ thuộc tài khoản (tab Hồ sơ bệnh án). */
    @GetMapping("/summary")
    public RecordSummary summary(@AuthenticationPrincipal AuthUser me) {
        return service.summary(me.id());
    }

    @GetMapping("/{appointmentId}")
    public RecordDetail detail(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId) {
        return service.detail(me.id(), appointmentId);
    }

    /**
     * Stream file sau khi kiểm sở hữu (không dùng presigned URL). Chỉ ảnh PNG/JPEG/WEBP và PDF được mở inline; loại khác
     * tải xuống dạng octet-stream để file HTML/SVG không chạy script trong origin của app (TL Action Item 2).
     */
    @GetMapping("/{appointmentId}/lab-orders/{labOrderId}/file")
    public ResponseEntity<byte[]> labFile(@AuthenticationPrincipal AuthUser me, @PathVariable Long appointmentId,
                                          @PathVariable Long labOrderId) {
        LabFile f = service.labFile(me.id(), appointmentId, labOrderId);
        ContentDisposition disposition = f.inline()
                ? ContentDisposition.inline().build()
                : ContentDisposition.attachment().filename("ket-qua-" + labOrderId).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(f.bytes());
    }
}
