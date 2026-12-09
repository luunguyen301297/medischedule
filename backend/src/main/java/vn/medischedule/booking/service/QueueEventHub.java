package vn.medischedule.booking.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.common.exception.ApiException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hub SSE thông báo thay đổi hàng đợi tới các màn hình gọi số công khai (/queue-display), giới hạn kết nối theo IP.
 * Lưu ý triển khai sau reverse proxy: đặt server.forward-headers-strategy=native khi proxy tin cậy đã ghi đè X-Forwarded-For.
 */
@Slf4j
@Component
public class QueueEventHub {

    static final long TIMEOUT_MS = Duration.ofMinutes(30).toMillis();
    static final int MAX_STREAMS_PER_IP = 10;

    private final List<Conn> emitters = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> streamsByIp = new ConcurrentHashMap<>();
    private final ExecutorService ownExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "queue-display-sse");
        t.setDaemon(true);
        return t;
    });
    Executor executor = ownExecutor;

    @PreDestroy
    void shutdown() {
        ownExecutor.shutdownNow();
    }

    public SseEmitter subscribe(String ip) {
        String key = ip == null || ip.isBlank() ? "unknown" : ip;
        streamsByIp.compute(key, (k, count) -> {
            int next = (count == null ? 0 : count) + 1;
            if (next > MAX_STREAMS_PER_IP) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                        "Quá nhiều màn hình gọi số kết nối từ cùng địa chỉ mạng");
            }
            return next;
        });

        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        Conn conn = new Conn(emitter);
        emitters.add(conn);
        Runnable cleanup = () -> {
            if (conn.closed.compareAndSet(false, true)) {
                emitters.remove(conn);
                streamsByIp.computeIfPresent(key, (k, count) -> count <= 1 ? null : count - 1);
            }
        };
        conn.cleanup = cleanup;
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());
        send(conn, "connected", Map.of("ok", true));
        return emitter;
    }

    public void broadcastRefresh(Long appointmentId) {
        if (emitters.isEmpty()) {
            return;
        }
        Map<String, Object> payload = appointmentId == null
                ? Map.of("ts", System.currentTimeMillis())
                : Map.of("appointmentId", appointmentId, "ts", System.currentTimeMillis());
        for (Conn c : emitters) {
            send(c, "queue-updated", payload);
        }
    }

    @Scheduled(fixedDelay = 25_000)
    void heartbeat() {
        for (Conn c : emitters) {
            send(c, "ping", Map.of("ts", System.currentTimeMillis()));
        }
    }

    int activeStreamCountForIp(String ip) {
        return streamsByIp.getOrDefault(ip, 0);
    }

    private void send(Conn conn, String event, Object data) {
        if (conn.closed.get()) {
            return;
        }
        executor.execute(() -> {
            if (conn.closed.get()) {
                return;
            }
            try {
                conn.emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                conn.cleanup.run();
            }
        });
    }

    private static final class Conn {
        final SseEmitter emitter;
        final AtomicBoolean closed = new AtomicBoolean(false);
        volatile Runnable cleanup = () -> {};

        Conn(SseEmitter emitter) {
            this.emitter = emitter;
        }
    }
}
