package vn.medischedule.support.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Registry kết nối SSE trong bộ nhớ (một instance — D4). Kênh nhân viên chung một khoá; mỗi khách một khoá theo chủ hội
 * thoại, đăng ký được cả khi chưa có hội thoại. Không giữ Last-Event-ID: client tải lại qua REST mỗi lần (nối lại).
 */
@Slf4j
@Component
public class SupportEventHub implements SupportEventPublisher {

    static final String STAFF_CHANNEL = "staff";
    static final long TIMEOUT_MS = Duration.ofMinutes(30).toMillis();

    private final Map<String, Set<SseEmitter>> channels = new ConcurrentHashMap<>();

    public SseEmitter subscribeCustomer(String customerKey) {
        return register(customerKey);
    }

    public SseEmitter subscribeStaff() {
        return register(STAFF_CHANNEL);
    }

    @Override
    public void toCustomer(String customerKey, String eventName, Object data) {
        send(customerKey, eventName, data);
    }

    @Override
    public void toStaff(String eventName, Object data) {
        send(STAFF_CHANNEL, eventName, data);
    }

    /** Comment ping mỗi 25 giây để proxy không cắt kết nối im lặng; kết nối chết thì bị gỡ ở đây. */
    @Scheduled(fixedRate = 25_000, initialDelay = 25_000)
    public void ping() {
        channels.forEach((key, set) -> set.forEach(em -> {
            try {
                em.send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException ex) {
                remove(key, em);
            }
        }));
    }

    /** Số kết nối đang mở (test / theo dõi). */
    int connectionCount() {
        return channels.values().stream().mapToInt(Set::size).sum();
    }

    private SseEmitter register(String key) {
        SseEmitter em = new SseEmitter(TIMEOUT_MS);
        channels.computeIfAbsent(key, k -> new CopyOnWriteArraySet<>()).add(em);
        em.onCompletion(() -> remove(key, em));
        em.onTimeout(() -> remove(key, em));
        em.onError(ex -> remove(key, em));
        try {
            // Gửi ngay một comment để header được flush, fetch phía client resolve và gọi onOpen
            em.send(SseEmitter.event().comment("connected"));
        } catch (IOException ex) {
            remove(key, em);
        }
        return em;
    }

    private void send(String key, String eventName, Object data) {
        Set<SseEmitter> set = channels.get(key);
        if (set == null) {
            return;
        }
        for (SseEmitter em : set) {
            try {
                em.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                log.debug("Bỏ kết nối SSE {} đã đóng: {}", key, ex.getMessage());
                remove(key, em);
            }
        }
    }

    private void remove(String key, SseEmitter em) {
        channels.computeIfPresent(key, (k, set) -> {
            set.remove(em);
            return set.isEmpty() ? null : set;
        });
    }
}
