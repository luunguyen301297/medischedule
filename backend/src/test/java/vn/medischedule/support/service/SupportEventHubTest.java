package vn.medischedule.support.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.common.exception.ApiException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Registry SSE: thêm / gỡ nguyên tử theo khoá, giới hạn stream khách theo IP và theo khoá (review Major 1, 2). */
class SupportEventHubTest {

    /** Emitter ghi lại nội dung được gửi và việc bị đóng (không cần servlet). */
    static class RecordingEmitter extends SseEmitter {
        final List<String> sent = new ArrayList<>();
        volatile boolean completed;

        @Override
        public synchronized void send(SseEventBuilder builder) {
            sent.add(builder.build().stream().map(d -> String.valueOf(d.getData())).collect(Collectors.joining()));
        }

        @Override
        public synchronized void complete() {
            completed = true;
        }

        boolean got(String text) {
            return sent.stream().anyMatch(s -> s.contains(text));
        }
    }

    static class TestHub extends SupportEventHub {
        TestHub(int streamsPerIp) {
            super(streamsPerIp, Runnable::run);
        }

        @Override
        SseEmitter newEmitter() {
            return new RecordingEmitter();
        }
    }

    TestHub hub = new TestHub(10);

    @Test
    void emitterRegisteredAfterOldOneWasDroppedStillReceivesEvents() {
        // F5: emitter cũ hoàn tất làm set rỗng và bị gỡ khỏi map, emitter mới đăng ký cùng khoá phải vẫn nhận tin
        RecordingEmitter old = (RecordingEmitter) hub.subscribeCustomer("v:a", "1.1.1.1");
        hub.dropEmitter("v:a", old);
        RecordingEmitter fresh = (RecordingEmitter) hub.subscribeCustomer("v:a", "1.1.1.1");

        hub.toCustomer("v:a", "message", Map.of("body", "xin chao"));

        assertThat(fresh.got("xin chao")).isTrue();
        assertThat(old.got("xin chao")).isFalse();
        assertThat(hub.connectionCount()).isEqualTo(1);
    }

    @Test
    void concurrentRegisterAndDropOnSameKeyNeverOrphansAnEmitter() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<RecordingEmitter> kept = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch go = new CountDownLatch(1);
        TestHub staffHub = new TestHub(10);
        for (int i = 0; i < 400; i++) {
            boolean keep = i % 2 == 0;
            pool.submit(() -> {
                go.await();
                RecordingEmitter em = (RecordingEmitter) staffHub.subscribeStaff();
                if (keep) {
                    kept.add(em);
                } else {
                    staffHub.dropEmitter(SupportEventHub.STAFF_CHANNEL, em);
                }
                return null;
            });
        }
        go.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        staffHub.toStaff("conversation", Map.of("n", "ping-all"));
        assertThat(kept).hasSize(200).allMatch(em -> em.got("ping-all"));
        assertThat(staffHub.connectionCount()).isEqualTo(200);
    }

    @Test
    void customerStreamsPerIpAreCappedAndSlotsComeBackWhenClosed() {
        TestHub small = new TestHub(2);
        SseEmitter a = small.subscribeCustomer("v:a", "9.9.9.9");
        small.subscribeCustomer("v:b", "9.9.9.9");

        assertThatThrownBy(() -> small.subscribeCustomer("v:c", "9.9.9.9"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS))
                .extracting("code").isEqualTo("RATE_LIMITED");
        // IP khác và kênh nhân viên không bị ảnh hưởng
        small.subscribeCustomer("v:c", "8.8.8.8");
        small.subscribeStaff();
        small.subscribeStaff();
        small.subscribeStaff();

        small.dropEmitter("v:a", a);
        small.dropEmitter("v:a", a); // gỡ hai lần chỉ trả suất một lần
        assertThat(small.streamsOf("9.9.9.9")).isEqualTo(1);
        small.subscribeCustomer("v:d", "9.9.9.9");
        assertThat(small.streamsOf("9.9.9.9")).isEqualTo(2);
    }

    @Test
    void fourthStreamOfSameCustomerClosesTheOldest() {
        RecordingEmitter first = (RecordingEmitter) hub.subscribeCustomer("v:a", "1.1.1.1");
        RecordingEmitter second = (RecordingEmitter) hub.subscribeCustomer("v:a", "1.1.1.1");
        RecordingEmitter third = (RecordingEmitter) hub.subscribeCustomer("v:a", "1.1.1.1");
        RecordingEmitter fourth = (RecordingEmitter) hub.subscribeCustomer("v:a", "1.1.1.1");

        assertThat(first.completed).isTrue();
        assertThat(second.completed || third.completed || fourth.completed).isFalse();
        assertThat(hub.connectionCount()).isEqualTo(SupportEventHub.MAX_PER_CUSTOMER);
        assertThat(hub.streamsOf("1.1.1.1")).isEqualTo(SupportEventHub.MAX_PER_CUSTOMER);

        hub.toCustomer("v:a", "message", Map.of("body", "moi"));
        assertThat(first.got("moi")).isFalse();
        assertThat(fourth.got("moi")).isTrue();
    }
}
