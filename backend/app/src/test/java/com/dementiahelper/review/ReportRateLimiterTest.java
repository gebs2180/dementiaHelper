package com.dementiahelper.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ReportRateLimiterTest {

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-11-30T12:00:00Z");

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MutableClock clock = new MutableClock();

    @Test
    void limitsEachAddressPerWindow() {
        var limiter = new ReportRateLimiter(new ReviewProperties.Reports(2, 100, Duration.ofHours(1)), clock);
        assertThat(limiter.tryAcquire("192.0.2.1")).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.1")).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.1")).isFalse();
        assertThat(limiter.tryAcquire("192.0.2.2")).isTrue();

        clock.now = clock.now.plus(Duration.ofMinutes(61));
        assertThat(limiter.tryAcquire("192.0.2.1")).isTrue();
    }

    @Test
    void limitsEveryoneTogether() {
        var limiter = new ReportRateLimiter(new ReviewProperties.Reports(5, 3, Duration.ofHours(1)), clock);
        assertThat(limiter.tryAcquire("192.0.2.1")).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.2")).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.3")).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.4")).isFalse();

        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("192.0.2.4")).isTrue();
    }

    @Test
    void refusedAttemptsDontCount() {
        var limiter = new ReportRateLimiter(new ReviewProperties.Reports(1, 100, Duration.ofHours(1)), clock);
        assertThat(limiter.tryAcquire("192.0.2.1")).isTrue();
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.tryAcquire("192.0.2.1")).isFalse();
        }
        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("192.0.2.1")).isTrue();
    }
}
