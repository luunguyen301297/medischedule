package vn.medischedule.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Map;

/** Lỗi nghiệp vụ trả về client: mã lỗi ổn định + thông báo tiếng Việt (+ lỗi theo trường nếu có). */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Map<String, String> fields;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = fields;
    }

    public static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static ApiException validation(String code, String message, Map<String, String> fields) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message, fields);
    }

    public static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }

    public static ApiException unauthorized(String code, String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, code, message);
    }
}
