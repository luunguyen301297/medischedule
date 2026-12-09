package vn.medischedule.booking.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.common.exception.ApiException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QueueEventHubTest {

    private QueueEventHub hub;

    @BeforeEach
    void setUp() {
        hub = new QueueEventHub();
        hub.executor = Runnable::run;
    }

    @AfterEach
    void tearDown() {
        hub.shutdown();
    }

    @Test
    void subscribe_enforcesPerIpLimitAndReleasesOnCompleteOrBroadcastFailure() {
        String ip = "192.168.1.50";
        SseEmitter[] list = new SseEmitter[QueueEventHub.MAX_STREAMS_PER_IP];
        for (int i = 0; i < QueueEventHub.MAX_STREAMS_PER_IP; i++) {
            list[i] = hub.subscribe(ip);
        }
        assertThat(hub.activeStreamCountForIp(ip)).isEqualTo(QueueEventHub.MAX_STREAMS_PER_IP);

        assertThatThrownBy(() -> hub.subscribe(ip))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("RATE_LIMITED");

        // Khi emitter đã complete mà broadcastRefresh gửi tiếp -> ném IllegalStateException -> cleanup giảm streamsByIp
        list[0].complete();
        hub.broadcastRefresh(99L);
        assertThat(hub.activeStreamCountForIp(ip)).isEqualTo(QueueEventHub.MAX_STREAMS_PER_IP - 1);

        SseEmitter next = hub.subscribe(ip);
        assertThat(next).isNotNull();
    }
}
