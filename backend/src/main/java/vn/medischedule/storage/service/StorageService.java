package vn.medischedule.storage.service;

import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import vn.medischedule.common.config.AppProperties;
import vn.medischedule.common.exception.ApiException;

import java.util.Map;
import java.util.UUID;

/** Lưu / đọc file trên MinIO (bucket MINIO_BUCKET). */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageService {

    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final Map<String, String> IMAGE_TYPES = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private final MinioClient minio;
    private final AppProperties props;

    public record StoredObject(byte[] bytes, String contentType) {}

    /** Ảnh công khai cho trang chủ: lưu ở site/{uuid}.{ext}. */
    public String uploadPublicImage(MultipartFile file) {
        String type = file.getContentType();
        if (type == null || !IMAGE_TYPES.containsKey(type)) {
            throw ApiException.badRequest("INVALID_IMAGE", "Chỉ nhận ảnh JPG, PNG hoặc WEBP");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw ApiException.badRequest("IMAGE_TOO_LARGE", "Ảnh tối đa 5 MB");
        }
        String key = "site/" + UUID.randomUUID() + "." + IMAGE_TYPES.get(type);
        put(file, key, type);
        return key;
    }

    /**
     * File riêng tư: lưu ở private/{folder}/{uuid}.{ext}, không đọc được qua đường công khai (chỉ phục vụ site/).
     * allowedTypes: content-type → đuôi file. Sai loại / quá cỡ thì 400 với mã lỗi người gọi đưa vào.
     */
    public String uploadPrivate(MultipartFile file, String folder, Map<String, String> allowedTypes, long maxBytes,
                                ApiException typeError, ApiException sizeError) {
        String type = file.getContentType();
        if (type == null || !allowedTypes.containsKey(type)) {
            throw typeError;
        }
        if (file.getSize() > maxBytes) {
            throw sizeError;
        }
        String key = "private/" + folder + "/" + UUID.randomUUID() + "." + allowedTypes.get(type);
        put(file, key, type);
        return key;
    }

    /** Xoá object; lỗi MinIO chỉ ghi log (dòng DB đã xoá thì coi như xong, còn lại là file mồ côi). */
    public void delete(String key) {
        try {
            minio.removeObject(RemoveObjectArgs.builder().bucket(bucket()).object(key).build());
        } catch (Exception e) {
            log.warn("Không xoá được object {} trên MinIO: {}", key, e.getMessage());
        }
    }

    private void put(MultipartFile file, String key, String type) {
        try (var in = file.getInputStream()) {
            minio.putObject(PutObjectArgs.builder()
                    .bucket(bucket()).object(key)
                    .stream(in, file.getSize(), -1)
                    .contentType(type)
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("Không lưu được file lên MinIO", e);
        }
    }

    public StoredObject read(String key) {
        if (key.contains("..")) {
            throw ApiException.notFound("FILE_NOT_FOUND", "Không tìm thấy file");
        }
        try {
            var stat = minio.statObject(StatObjectArgs.builder().bucket(bucket()).object(key).build());
            try (var in = minio.getObject(GetObjectArgs.builder().bucket(bucket()).object(key).build())) {
                return new StoredObject(in.readAllBytes(), stat.contentType());
            }
        } catch (ErrorResponseException e) {
            throw ApiException.notFound("FILE_NOT_FOUND", "Không tìm thấy file");
        } catch (Exception e) {
            throw new IllegalStateException("Không đọc được file từ MinIO", e);
        }
    }

    private String bucket() {
        return props.minio().bucket();
    }
}
