package com.dementiahelper.review;

import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.ResourceType;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Marks live listings past their freshness window as stale (docs/architecture.md, "Freshness"): still shown, with a
 * "may be out of date" note, and in the re-verify queue ({@code GET /api/review/resources?status=STALE}). Re-verifying
 * a listing makes it live again. Listings from official APIs follow their source's sync instead (stale when its last
 * sync failed or it is past the source's max age): see {@code ingest.SyncWorker}.
 */
@Component
class FreshnessSweep {

    private static final Logger log = LoggerFactory.getLogger(FreshnessSweep.class);

    private final Directory directory;
    private final ReviewProperties properties;

    FreshnessSweep(Directory directory, ReviewProperties properties) {
        this.directory = directory;
        this.properties = properties;
    }

    /** The window for each type that has one. */
    Map<ResourceType, Duration> windows() {
        Map<ResourceType, Duration> windows = new LinkedHashMap<>();
        windows.put(ResourceType.SUPPORT_GROUP, properties.freshness().supportGroups());
        windows.put(ResourceType.HELPLINE, properties.freshness().helplines());
        windows.put(ResourceType.PROGRAM, properties.freshness().programs());
        windows.put(ResourceType.ORGANIZATION, properties.freshness().organizations());
        return windows;
    }

    /** Returns how many listings went stale. */
    int sweep(Instant now) {
        int total = 0;
        for (Map.Entry<ResourceType, Duration> w : windows().entrySet()) {
            int stale = directory.markStale(w.getKey(), now.minus(w.getValue()));
            if (stale > 0) {
                log.info("Freshness sweep: {} {} listing(s) now stale", stale, w.getKey());
            }
            total += stale;
        }
        return total;
    }
}
