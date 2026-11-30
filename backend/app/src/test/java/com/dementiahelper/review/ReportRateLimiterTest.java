package com.dementiahelper.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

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
    private final UUID listing = UUID.randomUUID();
    private final UUID otherListing = UUID.randomUUID();

    private static ReviewProperties.Reports limits(int perClient, int perListing, int total) {
        return new ReviewProperties.Reports(perClient, perListing, total, Duration.ofHours(1));
    }

    @Test
    void limitsEachAddressPerWindow() {
        var limiter = new ReportRateLimiter(limits(2, 1000, 100), clock);
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isFalse();
        assertThat(limiter.tryAcquire("192.0.2.2", listing)).isTrue();

        clock.now = clock.now.plus(Duration.ofMinutes(61));
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
    }

    @Test
    void limitsEveryoneTogether() {
        var limiter = new ReportRateLimiter(limits(5, 1000, 3), clock);
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.2", listing)).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.3", listing)).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.4", listing)).isFalse();

        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("192.0.2.4", listing)).isTrue();
    }

    @Test
    void refusedAttemptsDontCount() {
        var limiter = new ReportRateLimiter(limits(1, 1000, 100), clock);
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.tryAcquire("192.0.2.1", listing)).isFalse();
        }
        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
    }

    @Test
    void limitsEachListingWithoutBlockingOthers() {
        var limiter = new ReportRateLimiter(limits(1000, 20, 1000), clock);
        for (int i = 0; i < 20; i++) {
            assertThat(limiter.tryAcquire("192.0.2." + i, listing)).isTrue();
        }
        assertThat(limiter.tryAcquire("192.0.2.99", listing)).isFalse();
        assertThat(limiter.tryAcquire("192.0.2.99", otherListing)).isTrue();

        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("192.0.2.99", listing)).isTrue();
    }

    @Test
    void refusedByListingDoesNotUseUpTheAddressOrTotal() {
        var limiter = new ReportRateLimiter(limits(1, 1, 2), clock);
        assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
        assertThat(limiter.tryAcquire("192.0.2.2", listing)).isFalse();
        assertThat(limiter.tryAcquire("192.0.2.2", otherListing)).isTrue();
    }

    @Test
    void totalBackstopLogsOneErrorPerWindowWithoutAddresses() {
        Logger logger = (Logger) LoggerFactory.getLogger(ReportRateLimiter.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            var limiter = new ReportRateLimiter(limits(1000, 1000, 2), clock);
            assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
            assertThat(limiter.tryAcquire("192.0.2.2", listing)).isTrue();
            assertThat(appender.list).isEmpty();
            for (int i = 0; i < 5; i++) {
                assertThat(limiter.tryAcquire("192.0.2.3", listing)).isFalse();
            }
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.ERROR);
            assertThat(appender.list.get(0).getFormattedMessage()).doesNotContain("192.0.2");

            clock.now = clock.now.plus(Duration.ofHours(1));
            assertThat(limiter.tryAcquire("192.0.2.1", listing)).isTrue();
            assertThat(limiter.tryAcquire("192.0.2.2", listing)).isTrue();
            assertThat(limiter.tryAcquire("192.0.2.3", listing)).isFalse();
            assertThat(limiter.tryAcquire("192.0.2.3", listing)).isFalse();
            assertThat(appender.list).hasSize(2);
        } finally {
            logger.detachAppender(appender);
        }
    }
}
