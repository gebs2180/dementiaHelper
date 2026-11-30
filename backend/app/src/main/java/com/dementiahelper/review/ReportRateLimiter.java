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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Limits anonymous "Report a problem" submissions: so many per client address and per listing per window, plus a
 * total that is only a backstop. A flood on one listing hits its own cap and can't block reports on other listings;
 * the total is high enough that real reports never reach it, and when it is hit one ERROR line a window is logged
 * (Sentry picks it up) so the refusals are not silent. Counts live in memory only, per app instance, keyed by a
 * hash of the address with a salt made at startup, so the
 * address is never stored and the keys mean nothing after a restart. Fixed windows: simple, and good enough to stop
 * a script from flooding the reviewers' queue.
 */
@Component
class ReportRateLimiter {

    private record Window(Instant start, int count) {
    }

    private static final Logger log = LoggerFactory.getLogger(ReportRateLimiter.class);

    private final ReviewProperties.Reports limits;
    private final Clock clock;
    private final byte[] salt = new byte[32];
    private final Map<String, Window> perClient = new ConcurrentHashMap<>();
    private final Map<UUID, Window> perListing = new ConcurrentHashMap<>();
    private Window total;
    private boolean totalAlerted;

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

    /**
     * Counts a report from {@code clientAddress} about {@code listingId}; false when it is over a limit and should be
     * refused. Refused attempts don't count.
     */
    synchronized boolean tryAcquire(String clientAddress, UUID listingId) {
        Instant now = clock.instant();
        Duration window = limits.window();
        if (!now.isBefore(total.start().plus(window))) {
            total = new Window(now, 0);
            totalAlerted = false;
            perClient.values().removeIf(w -> !now.isBefore(w.start().plus(window)));
            perListing.values().removeIf(w -> !now.isBefore(w.start().plus(window)));
        }
        if (total.count() >= limits.total()) {
            if (!totalAlerted) {
                totalAlerted = true;
                // No address, hash or report text here: this line goes to Sentry.
                log.error("Report a problem: total limit of {} reports per {} reached; refusing all reports until the window ends",
                        limits.total(), window);
            }
            return false;
        }
        Window listing = current(perListing.get(listingId), now, window);
        if (listing.count() >= limits.perListing()) {
            return false;
        }
        String key = hash(clientAddress == null ? "" : clientAddress);
        Window client = current(perClient.get(key), now, window);
        if (client.count() >= limits.perClient()) {
            return false;
        }
        perListing.put(listingId, new Window(listing.start(), listing.count() + 1));
        perClient.put(key, new Window(client.start(), client.count() + 1));
        total = new Window(total.start(), total.count() + 1);
        return true;
    }

    private static Window current(Window w, Instant now, Duration window) {
        return w == null || !now.isBefore(w.start().plus(window)) ? new Window(now, 0) : w;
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
