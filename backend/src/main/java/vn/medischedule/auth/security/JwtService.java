package vn.medischedule.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;
import vn.medischedule.auth.domain.User;
import vn.medischedule.common.config.AppProperties;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

/** Tạo và đọc access token (HS256). Token chứa id, email, role. */
@Service
public class JwtService {

    public static final String PURPOSE_MFA = "MFA_CHALLENGE";
    public static final String PURPOSE_DOCTOR_ACTIVATE = "DOCTOR_ACTIVATE";

    private final SecretKey key;
    private final Duration ttl;

    public JwtService(AppProperties props) {
        byte[] secret = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("JWT_SECRET phải dài ít nhất 32 ký tự");
        }
        this.key = Keys.hmacShaKeyFor(secret);
        this.ttl = Duration.ofMinutes(props.jwt().ttlMinutes());
    }

    public String issue(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("email", user.getEmail())
                .claim("role", user.getRole().getCode())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key)
                .compact();
    }

    public long ttlSeconds() {
        return ttl.toSeconds();
    }

    /** Ký token tạm một mục đích (vd. chờ 2FA 5 phút hoặc phiên kích hoạt bác sĩ 15 phút); bị JwtAuthFilter từ chối. */
    public String issuePurposeToken(Long userId, String purpose, Duration purposeTtl) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("purpose", purpose)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(purposeTtl)))
                .signWith(key)
                .compact();
    }

    /** Giải mã token tạm đúng mục đích chỉ định; sai mục đích hoặc hết hạn -> rỗng. */
    public Optional<Long> parsePurposeToken(String token, String expectedPurpose) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            String purpose = c.get("purpose", String.class);
            if (!expectedPurpose.equals(purpose)) {
                return Optional.empty();
            }
            return Optional.of(Long.valueOf(c.getSubject()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Trả về rỗng nếu token sai chữ ký, hết hạn, sai định dạng hoặc là token tạm có claim purpose (TL Action Item #1). */
    public Optional<AuthUser> parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (c.get("purpose", String.class) != null) {
                return Optional.empty();
            }
            return Optional.of(new AuthUser(Long.valueOf(c.getSubject()), c.get("email", String.class), c.get("role", String.class)));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
