package com.dementiahelper.review;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Limits anonymous "Report a problem" submissions: so many per client address per window, and so many in total.
 * Counts live in memory only, per app instance, keyed by a hash of the address with a salt made at startup, so the
 * address is never stored and the keys mean nothing after a restart. Fixed windows: simple, and good enough to stop
 * a script from flooding the reviewers' queue.
 */
@Component
class ReportRateLimiter {

    private record Window(Instant start, int count) {
    }

    private final ReviewProperties.Reports limits;
    private final Clock clock;
    private final byte[] salt = new byte[32];
    private final Map<String, Window> perClient = new ConcurrentHashMap<>();
    private Window total;

    @Autowired
    ReportRateLimiter(ReviewProperties properties) {
        this(properties.reports(), Clock.systemUTC());
    }

    ReportRateLimiter(ReviewProperties.Reports limits, Clock clock) {
        this.limits = limits;
        this.clock = clock;
        new SecureRandom().nextBytes(salt);
        this.total = new Window(clock.instant(), 0);
    }

    /** Counts a report from {@code clientAddress}; false when it is over a limit and should be refused. */
    synchronized boolean tryAcquire(String clientAddress) {
        Instant now = clock.instant();
        Duration window = limits.window();
        if (!now.isBefore(total.start().plus(window))) {
            total = new Window(now, 0);
            perClient.values().removeIf(w -> !now.isBefore(w.start().plus(window)));
        }
        if (total.count() >= limits.total()) {
            return false;
        }
        String key = hash(clientAddress == null ? "" : clientAddress);
        Window w = perClient.get(key);
        if (w == null || !now.isBefore(w.start().plus(window))) {
            w = new Window(now, 0);
        }
        if (w.count() >= limits.perClient()) {
            return false;
        }
        perClient.put(key, new Window(w.start(), w.count() + 1));
        total = new Window(total.start(), total.count() + 1);
        return true;
    }

    private String hash(String address) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(salt);
            return HexFormat.of().formatHex(sha.digest(address.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
