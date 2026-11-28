package vn.medischedule.booking.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.medischedule.common.exception.ApiException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giới hạn số lần gửi đặt lịch từ trang chủ: tối đa {@link #MAX_REQUESTS} lần / {@link #WINDOW} cho mỗi khóa (IP của
 * khách hoặc id tài khoản). Đếm trong bộ nhớ, khởi động lại thì đếm lại (GĐ-04 của web-booking).
 */
@Component
public class BookingRateLimiter {

    static final int MAX_REQUESTS = 10;
    static final Duration WINDOW = Duration.ofMinutes(10);
    /** Quá số khóa này thì dọn các khóa đã hết hạn, tránh map phình mãi. */
    private static final int PURGE_AT = 10_000;

    private final Map<String, ArrayDeque<Instant>> hits = new ConcurrentHashMap<>();

    /** Đổi được trong test. */
    Clock clock = Clock.systemUTC();

    /** Ghi nhận một lần gửi; vượt giới hạn → 429 RATE_LIMITED. */
    public void check(String key) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        if (hits.size() > PURGE_AT) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty() || !e.getValue().peekLast().isAfter(cutoff);
                }
            });
        }
        ArrayDeque<Instant> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && !q.peekFirst().isAfter(cutoff)) {
                q.pollFirst();
            }
            if (q.size() >= MAX_REQUESTS) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                        "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút");
            }
            q.addLast(now);
        }
    }
}
