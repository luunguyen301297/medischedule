package vn.medischedule.support.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.common.config.AppProperties;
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
 * Registry kết nối SSE trong bộ nhớ (một instance — D4). Kênh nhân viên chung một khoá; mỗi khách một khoá theo chủ hội
 * thoại, đăng ký được cả khi chưa có hội thoại. Không giữ Last-Event-ID: client tải lại qua REST mỗi lần (nối lại).
 * <ul>
 *   <li>Thêm / gỡ emitter đều qua {@code channels.compute} nên nguyên tử theo khoá: không có emitter "mồ côi" nằm trong
 *       set đã bị bỏ khỏi map.</li>
 *   <li>Stream khách (không cần đăng nhập) bị giới hạn: tối đa {@code streamsPerIp} kết nối đồng thời mỗi IP (vượt → 429)
 *       và {@link #MAX_PER_CUSTOMER} kết nối mỗi khoá khách (vượt → đóng kết nối cũ nhất). Kênh nhân viên không giới hạn.</li>
 *   <li>Ghi sự kiện chạy trên một luồng riêng: kết nối treo không giữ luồng request đang gửi tin.</li>
 * </ul>
 */
@Slf4j
@Component
public class SupportEventHub implements SupportEventPublisher {

    static final String STAFF_CHANNEL = "staff";
    static final long TIMEOUT_MS = Duration.ofMinutes(30).toMillis();
    static final int MAX_PER_CUSTOMER = 3;

    private final Map<String, List<Conn>> channels = new ConcurrentHashMap<>();
    private final Map<String, Integer> streamsByIp = new ConcurrentHashMap<>();
    private final int streamsPerIp;
    private final ExecutorService ownExecutor;

    /** Nơi chạy việc ghi sự kiện; test đặt {@code Runnable::run} để chạy đồng bộ. */
    Executor executor;

    @Autowired
    public SupportEventHub(AppProperties props) {
        this(props.support() == null ? 10 : props.support().streamsPerIp(), null);
    }

    SupportEventHub(int streamsPerIp, Executor executor) {
        this.streamsPerIp = streamsPerIp;
        if (executor == null) {
            this.ownExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "support-sse");
                t.setDaemon(true);
                return t;
            });
            this.executor = ownExecutor;
        } else {
            this.ownExecutor = null;
            this.executor = executor;
        }
    }

    @PreDestroy
    void shutdown() {
        if (ownExecutor != null) {
            ownExecutor.shutdownNow();
        }
    }

    /** Stream của khách; {@code ip} đã giữ quá {@code streamsPerIp} kết nối → 429 RATE_LIMITED. */
    public SseEmitter subscribeCustomer(String customerKey, String ip) {
        String ipKey = ip == null ? "?" : ip;
        AtomicBoolean allowed = new AtomicBoolean();
        streamsByIp.compute(ipKey, (k, n) -> {
            int count = n == null ? 0 : n;
            if (count >= streamsPerIp) {
                return n;
            }
            allowed.set(true);
            return count + 1;
        });
        if (!allowed.get()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Có quá nhiều kết nối chat từ mạng của bạn, vui lòng thử lại sau");
        }
        return register(customerKey, ipKey);
    }

    public SseEmitter subscribeStaff() {
        return register(STAFF_CHANNEL, null);
    }

    @Override
    public void toCustomer(String customerKey, String eventName, Object data) {
        executor.execute(() -> send(customerKey, eventName, data));
    }

    @Override
    public void toStaff(String eventName, Object data) {
        executor.execute(() -> send(STAFF_CHANNEL, eventName, data));
    }

    /** Comment ping mỗi 25 giây để proxy không cắt kết nối im lặng; kết nối chết thì bị gỡ ở đây. */
    @Scheduled(fixedRate = 25_000, initialDelay = 25_000)
    public void ping() {
        channels.forEach((key, list) -> list.forEach(c -> {
            try {
                c.emitter.send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException ex) {
                drop(key, c);
            }
        }));
    }

    /** Số kết nối đang mở (test / theo dõi). */
    int connectionCount() {
        return channels.values().stream().mapToInt(List::size).sum();
    }

    /** Số stream khách đang giữ của một IP (test). */
    int streamsOf(String ip) {
        return streamsByIp.getOrDefault(ip, 0);
    }

    /** Tạo emitter; test ghi đè để quan sát send / complete. */
    SseEmitter newEmitter() {
        return new SseEmitter(TIMEOUT_MS);
    }

    private SseEmitter register(String key, String ip) {
        Conn conn = new Conn(newEmitter(), ip);
        Conn[] evicted = new Conn[1];
        channels.compute(key, (k, list) -> {
            List<Conn> l = list == null ? new CopyOnWriteArrayList<>() : list;
            if (ip != null && l.size() >= MAX_PER_CUSTOMER) {
                evicted[0] = l.remove(0);
            }
            l.add(conn);
            return l;
        });
        if (evicted[0] != null) {
            // Gỡ khỏi map đã xong ở trên; release trả lại suất của IP; complete đóng kết nối phía client
            evicted[0].release(streamsByIp);
            evicted[0].emitter.complete();
        }
        SseEmitter em = conn.emitter;
        em.onCompletion(() -> drop(key, conn));
        em.onTimeout(() -> drop(key, conn));
        em.onError(ex -> drop(key, conn));
        try {
            // Gửi ngay một comment để header được flush, fetch phía client resolve và gọi onOpen
            em.send(SseEmitter.event().comment("connected"));
        } catch (IOException ex) {
            drop(key, conn);
        }
        return em;
    }

    private void send(String key, String eventName, Object data) {
        List<Conn> list = channels.get(key);
        if (list == null) {
            return;
        }
        for (Conn c : list) {
            try {
                c.emitter.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                log.debug("Bỏ kết nối SSE {} đã đóng: {}", key, ex.getMessage());
                drop(key, c);
            }
        }
    }

    /** Gỡ kết nối (nguyên tử theo khoá) và trả suất IP đúng một lần. */
    void drop(String key, Conn conn) {
        channels.computeIfPresent(key, (k, list) -> {
            list.remove(conn);
            return list.isEmpty() ? null : list;
        });
        conn.release(streamsByIp);
    }

    /** Một kết nối: emitter + IP khách (null với nhân viên); {@code released} chặn trừ đếm hai lần. */
    static final class Conn {
        final SseEmitter emitter;
        final String ip;
        private final AtomicBoolean released = new AtomicBoolean();

        Conn(SseEmitter emitter, String ip) {
            this.emitter = emitter;
            this.ip = ip;
        }

        void release(Map<String, Integer> streamsByIp) {
            if (ip != null && released.compareAndSet(false, true)) {
                streamsByIp.computeIfPresent(ip, (k, n) -> n <= 1 ? null : n - 1);
            }
        }
    }

    /** Test: gỡ emitter như khi kết nối hoàn tất (servlet thật gọi onCompletion). */
    void dropEmitter(String key, SseEmitter emitter) {
        List<Conn> list = channels.get(key);
        if (list != null) {
            list.stream().filter(c -> c.emitter == emitter).findFirst().ifPresent(c -> drop(key, c));
        }
    }
}
