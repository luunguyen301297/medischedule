package vn.medischedule.support.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Chủ hội thoại phía khách, suy ra ở controller từ JWT PATIENT hoặc mã trình duyệt — client không gửi id hội thoại nên
 * không có IDOR. Đúng một trong hai trường khác null.
 */
public record CustomerIdentity(Long patientUserId, String visitorTokenHash) {

    public CustomerIdentity {
        if ((patientUserId == null) == (visitorTokenHash == null)) {
            throw new IllegalArgumentException("Cần đúng một trong patientUserId / visitorTokenHash");
        }
    }

    public static CustomerIdentity patient(Long userId) {
        return new CustomerIdentity(Objects.requireNonNull(userId), null);
    }

    /** Mã trình duyệt (UUID) → lưu sha256 hex, không lưu mã gốc. */
    public static CustomerIdentity visitor(String rawToken) {
        return new CustomerIdentity(null, sha256(rawToken.toLowerCase(Locale.ROOT)));
    }

    public boolean isVisitor() {
        return patientUserId == null;
    }

    /** Khoá kênh SSE của khách. */
    public String channelKey() {
        return isVisitor() ? "v:" + visitorTokenHash : "p:" + patientUserId;
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
