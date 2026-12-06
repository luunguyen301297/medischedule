package vn.medischedule.support.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.common.exception.ApiException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Giới hạn tạo hội thoại vãng lai mới theo IP (R6): mặc định 5 / 10 phút, cửa sổ trượt. */
class VisitorRateLimiterTest {

    VisitorRateLimiter limiter = new VisitorRateLimiter(5, Duration.ofMinutes(10));
    Instant t0 = Instant.parse("2026-11-30T03:00:00Z");

    @Test
    void sixthNewConversationFromSameIpIsRejectedOtherIpsAreIndependent() {
        at(t0);
        for (int i = 0; i < 5; i++) {
            limiter.allowNew("1.2.3.4");
        }
        assertThatThrownBy(() -> limiter.allowNew("1.2.3.4")).isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("RATE_LIMITED");
        assertThatCode(() -> limiter.allowNew("5.6.7.8")).doesNotThrowAnyException();
    }

    @Test
    void windowSlides() {
        at(t0);
        for (int i = 0; i < 5; i++) {
            limiter.allowNew("1.2.3.4");
        }
        at(t0.plus(Duration.ofMinutes(10)).plusSeconds(1));
        assertThatCode(() -> limiter.allowNew("1.2.3.4")).doesNotThrowAnyException();
    }

    private void at(Instant now) {
        limiter.clock = Clock.fixed(now, ZoneOffset.UTC);
    }
}
