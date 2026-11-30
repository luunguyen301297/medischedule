package vn.medischedule.support.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.medischedule.common.config.AppProperties;
import vn.medischedule.common.exception.ApiException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giới hạn số hội thoại vãng lai MỚI mỗi IP (R6): khách đổi mã trình duyệt liên tục để spam. Đếm trong bộ nhớ, khởi động
 * lại thì đếm lại — chấp nhận.
 */
@Component
public class VisitorRateLimiter {

    /** Quá số khóa này thì dọn các khóa đã hết hạn, tránh map phình mãi. */
    private static final int PURGE_AT = 10_000;

    private final int max;
    private final Duration window;
    private final Map<String, ArrayDeque<Instant>> hits = new ConcurrentHashMap<>();

    /** Đổi được trong test. */
    Clock clock = Clock.systemUTC();

    @Autowired
    public VisitorRateLimiter(AppProperties props) {
        this(props.support() == null ? 5 : props.support().newConversationsPerIp(),
                Duration.ofMinutes(props.support() == null ? 10 : props.support().ipWindowMinutes()));
    }

    VisitorRateLimiter(int max, Duration window) {
        this.max = max;
        this.window = window;
    }

    /** Ghi nhận một lần tạo hội thoại mới từ {@code ip}; vượt giới hạn → 429 RATE_LIMITED. */
    public void allowNew(String ip) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);
        if (hits.size() > PURGE_AT) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty() || !e.getValue().peekLast().isAfter(cutoff);
                }
            });
        }
        ArrayDeque<Instant> q = hits.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && !q.peekFirst().isAfter(cutoff)) {
                q.pollFirst();
            }
            if (q.size() >= max) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                        "Bạn gửi tin quá nhanh, vui lòng chờ một lát rồi thử lại");
            }
            q.addLast(now);
        }
    }
}
