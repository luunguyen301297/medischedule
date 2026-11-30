package vn.medischedule.clinic.web;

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
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.clinic.dto.ClinicDtos.StaffDocumentRequest;
import vn.medischedule.clinic.dto.ClinicDtos.StaffDocumentResponse;
import vn.medischedule.clinic.service.StaffDocumentService;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Giấy tờ chuyên môn của nhân viên: chỉ ADMIN xem/thêm/xoá (kể cả chính nhân viên đó cũng không xem được). */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminStaffDocumentController {

    private final StaffDocumentService documents;

    @GetMapping("/staff-profiles/{userId}/documents")
    public List<StaffDocumentResponse> list(@PathVariable Long userId) {
        return documents.list(userId);
    }

    @PostMapping(value = "/staff-profiles/{userId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public StaffDocumentResponse add(@PathVariable Long userId,
                                     @Valid @ModelAttribute StaffDocumentRequest req,
                                     @RequestParam(value = "file", required = false) MultipartFile file,
                                     @AuthenticationPrincipal AuthUser me) {
        return documents.add(userId, req.type(), req.name(), file, me.id());
    }

    /** Nội dung file, mở thẳng trong trình duyệt; không cache vì là giấy tờ cá nhân. */
    @GetMapping("/staff-documents/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable Long id) {
        var f = documents.read(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(f.name(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(f.bytes());
    }

    @DeleteMapping("/staff-documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        documents.delete(id);
    }
}
