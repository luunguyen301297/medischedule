package vn.medischedule.clinic.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.clinic.domain.Staff;
import vn.medischedule.clinic.domain.StaffDocument;
import vn.medischedule.clinic.domain.StaffDocumentType;
import vn.medischedule.clinic.dto.ClinicDtos.StaffDocumentResponse;
import vn.medischedule.clinic.repository.StaffDocumentRepository;
import vn.medischedule.clinic.repository.StaffRepository;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.storage.service.StorageService;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Giấy tờ chuyên môn (ảnh/PDF chứng chỉ, bằng cấp) của hồ sơ nhân viên. Chỉ admin gọi (chặn ở controller).
 * ponytail: đếm tối đa 20 không khoá dòng, hai upload đồng thời có thể lên 21 (chỉ admin thao tác, chấp nhận).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class StaffDocumentService {

    static final int MAX_DOCUMENTS = 20;
    static final int MAX_NAME_LENGTH = 150;
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    static final Map<String, String> FILE_TYPES = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "application/pdf", "pdf");

    private final StaffRepository staff;
    private final StaffDocumentRepository documents;
    private final StorageService storage;

    public record DocumentFile(byte[] bytes, String contentType, String name) {}

    /** Giấy tờ mới nhất trước; chưa có hồ sơ nhân viên thì rỗng. */
    @Transactional(readOnly = true)
    public List<StaffDocumentResponse> list(Long userId) {
        return staff.findByUserId(userId)
                .map(st -> documents.findByStaffIdOrderByUploadedAtDescIdDesc(st.getId()).stream()
                        .map(StaffDocumentService::toResponse).toList())
                .orElse(List.of());
    }

    /**
     * Kiểm hồ sơ, loại, tên, số lượng rồi mới upload; lưu DB lỗi thì xoá object vừa upload.
     * Controller đã kiểm loại/tên bằng @Valid (lỗi có fields); ở đây kiểm lại cho người gọi khác.
     */
    public StaffDocumentResponse add(Long userId, String type, String name, MultipartFile file, Long uploadedBy) {
        Staff st = staff.findByUserId(userId)
                .orElseThrow(() -> ApiException.notFound("STAFF_PROFILE_NOT_FOUND", "Nhân viên chưa có hồ sơ"));
        StaffDocumentType docType = parseType(type);
        String docName = name == null ? "" : name.trim();
        if (docName.isEmpty()) {
            throw invalidName("Nhập tên giấy tờ");
        }
        if (docName.length() > MAX_NAME_LENGTH) {
            throw invalidName("Tên giấy tờ tối đa " + MAX_NAME_LENGTH + " ký tự");
        }
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("INVALID_DOCUMENT_FILE", "Chọn file giấy tờ");
        }
        if (documents.countByStaffId(st.getId()) >= MAX_DOCUMENTS) {
            throw new ApiException(HttpStatus.CONFLICT, "DOCUMENT_LIMIT_REACHED",
                    "Mỗi nhân viên tối đa " + MAX_DOCUMENTS + " giấy tờ");
        }
        String key = storage.uploadPrivate(file, "staff-documents/" + st.getId(), FILE_TYPES, MAX_FILE_BYTES,
                ApiException.badRequest("INVALID_DOCUMENT_FILE", "Chỉ nhận ảnh JPG, PNG, WEBP hoặc PDF"),
                ApiException.badRequest("DOCUMENT_TOO_LARGE", "File tối đa 10 MB"));
        try {
            StaffDocument doc = new StaffDocument();
            doc.setStaff(st);
            doc.setType(docType);
            doc.setName(docName);
            doc.setObjectKey(key);
            doc.setContentType(file.getContentType());
            doc.setSizeBytes(file.getSize());
            doc.setUploadedBy(uploadedBy);
            doc.setUploadedAt(OffsetDateTime.now());
            return toResponse(documents.saveAndFlush(doc));
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    /** Nội dung file theo id trong DB (client không bao giờ đưa khoá MinIO). */
    @Transactional(readOnly = true)
    public DocumentFile read(Long id) {
        StaffDocument doc = find(id);
        var obj = storage.read(doc.getObjectKey());
        return new DocumentFile(obj.bytes(), doc.getContentType(), doc.getName());
    }

    /** Xoá dòng DB; object MinIO chỉ xoá sau khi commit (rollback thì file vẫn còn cho dòng còn lại). */
    public void delete(Long id) {
        StaffDocument doc = find(id);
        String key = doc.getObjectKey();
        documents.delete(doc);
        documents.flush();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    storage.delete(key);
                }
            });
        } else {
            storage.delete(key);
        }
    }

    private StaffDocument find(Long id) {
        return documents.findById(id)
                .orElseThrow(() -> ApiException.notFound("DOCUMENT_NOT_FOUND", "Không tìm thấy giấy tờ"));
    }

    private static StaffDocumentType parseType(String type) {
        try {
            return StaffDocumentType.valueOf(type == null ? "" : type.trim());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_DOCUMENT_TYPE", "Chọn loại giấy tờ");
        }
    }

    private static ApiException invalidName(String message) {
        return ApiException.badRequest("INVALID_DOCUMENT_NAME", message);
    }

    private static StaffDocumentResponse toResponse(StaffDocument d) {
        return new StaffDocumentResponse(d.getId(), d.getType(), d.getName(), d.getContentType(), d.getSizeBytes(),
                d.getUploadedAt());
    }
}
