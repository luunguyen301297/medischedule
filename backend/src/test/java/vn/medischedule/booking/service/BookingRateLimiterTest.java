package vn.medischedule.booking.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.common.exception.ApiException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit test: tối đa 10 lần / 10 phút cho mỗi khóa, cửa sổ trượt (AC-04, GĐ-04 của web-booking). */
class BookingRateLimiterTest {

    BookingRateLimiter limiter = new BookingRateLimiter();
    Instant t0 = Instant.parse("2026-11-28T02:00:00Z");

    @Test
    void eleventhRequestInWindowIsRejectedAndOtherKeysAreIndependent() {
        at(t0);
        for (int i = 0; i < BookingRateLimiter.MAX_REQUESTS; i++) {
            limiter.check("ip:1.2.3.4");
        }
        assertThatThrownBy(() -> limiter.check("ip:1.2.3.4")).isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("RATE_LIMITED");
        assertThatCode(() -> limiter.check("user:20")).doesNotThrowAnyException();
    }

    @Test
    void oldRequestsLeaveTheWindow() {
        at(t0);
        for (int i = 0; i < BookingRateLimiter.MAX_REQUESTS; i++) {
            limiter.check("ip:1.2.3.4");
        }
        at(t0.plus(BookingRateLimiter.WINDOW).plusSeconds(1));
        assertThatCode(() -> limiter.check("ip:1.2.3.4")).doesNotThrowAnyException();
    }

    private void at(Instant now) {
        limiter.clock = Clock.fixed(now, ZoneOffset.UTC);
    }
}
