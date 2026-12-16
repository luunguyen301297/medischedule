package vn.medischedule.auth.service;

import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * Xác thực 2 lớp TOTP chuẩn RFC 6238 (HMAC-SHA1, 6 chữ số, chu kỳ 30 giây, Base32 RFC 4648).
 * Tương thích Google Authenticator, Microsoft Authenticator và Authy mà không cần kết nối mạng ngoài.
 */
@Service
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String ISSUER = "MediSchedule";
    private static final int SECRET_BYTES = 20;
    private static final int DIGITS = 6;
    private static final int PERIOD_SECONDS = 30;
    private static final int ALLOWED_DRIFT_STEPS = 1;
    private static final SecureRandom RANDOM = new SecureRandom();

    Clock clock = Clock.systemUTC();

    /** Sinh khóa bí mật Base32 32 ký tự (160-bit). */
    public String generateSecret() {
        byte[] raw = new byte[SECRET_BYTES];
        RANDOM.nextBytes(raw);
        return encodeBase32(raw);
    }

    /** URI otpauth:// chuẩn để tạo mã QR cho ứng dụng Authenticator. */
    public String buildOtpAuthUri(String accountLabel, String base32Secret) {
        String label = URLEncoder.encode(ISSUER + ":" + accountLabel, StandardCharsets.UTF_8).replace("+", "%20");
        String issuer = URLEncoder.encode(ISSUER, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + label
                + "?secret=" + base32Secret
                + "&issuer=" + issuer
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + PERIOD_SECONDS;
    }

    /** Tính mã 6 chữ số tại thời điểm chỉ định (phục vụ kiểm chứng và unit/integration test). */
    public String generateCode(String base32Secret, Instant at) {
        long step = at.getEpochSecond() / PERIOD_SECONDS;
        return codeAtStep(decodeBase32(base32Secret), step);
    }

    public String currentCode(String base32Secret) {
        return generateCode(base32Secret, Instant.now(clock));
    }

    /**
     * Kiểm tra mã 6 chữ số trong cửa sổ +-1 chu kỳ 30 giây và chống dùng lại mã (matchedStep > lastUsedStep).
     * Trả về bước thời gian khớp nếu hợp lệ, hoặc rỗng nếu sai / đã dùng.
     */
    public OptionalLong verifyCode(String base32Secret, String inputCode, Long lastUsedStep) {
        if (base32Secret == null || base32Secret.isBlank() || inputCode == null) {
            return OptionalLong.empty();
        }
        String normalized = inputCode.trim().replaceAll("\\s+", "");
        if (!normalized.matches("\\d{6}")) {
            return OptionalLong.empty();
        }
        byte[] secretBytes;
        try {
            secretBytes = decodeBase32(base32Secret);
        } catch (IllegalArgumentException e) {
            return OptionalLong.empty();
        }
        long currentStep = Instant.now(clock).getEpochSecond() / PERIOD_SECONDS;
        // Ưu tiên khớp bước hiện tại trước, sau đó -1 rồi +1
        long[] candidates = {currentStep, currentStep - ALLOWED_DRIFT_STEPS, currentStep + ALLOWED_DRIFT_STEPS};
        for (long step : candidates) {
            if (lastUsedStep != null && step <= lastUsedStep) {
                continue;
            }
            if (constantTimeEquals(codeAtStep(secretBytes, step), normalized)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    private static String codeAtStep(byte[] key, long step) {
        try {
            byte[] data = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return "%06d".formatted(otp);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không thể tính mã TOTP", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }

    static String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return sb.toString();
    }

    static byte[] decodeBase32(String base32) {
        String clean = base32.trim().replace("=", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Khóa Base32 rỗng");
        }
        byte[] out = new byte[clean.length() * 5 / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int index = 0;
        for (int i = 0; i < clean.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(clean.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("Ký tự Base32 không hợp lệ");
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[index++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return out;
    }
}
