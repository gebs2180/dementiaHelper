package com.dementiahelper.ingest;

import com.dementiahelper.directory.Directory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Runs queued syncs and owns the stale rule for synced listings. A listing from an official source is stale when:
 *
 * <ul>
 *   <li>its source's last run failed (every listing the run didn't confirm is marked at once), or
 *   <li>no successful run has confirmed it within its source's {@code max-age} (a missed or stuck schedule).
 * </ul>
 *
 * A later successful run that confirms or updates the listing makes it live again. The review module's freshness
 * sweep covers hand-checked types (support groups, helplines, programs) and never these.
 */
@Component
class SyncWorker {

    private static final Logger log = LoggerFactory.getLogger(SyncWorker.class);

    private final Map<String, SourceAdapter> adapters;
    private final SyncRuns runs;
    private final SyncEngine engine;
    private final Directory directory;
    private final IngestProperties properties;
    private final Clock clock = Clock.systemUTC();

    SyncWorker(List<SourceAdapter> adapters, SyncRuns runs, SyncEngine engine, Directory directory,
               IngestProperties properties) {
        this.adapters = adapters.stream().collect(Collectors.toUnmodifiableMap(SourceAdapter::source, Function.identity()));
        this.runs = runs;
        this.engine = engine;
        this.directory = directory;
        this.properties = properties;
    }

    /** The sources this app syncs, by code. */
    Map<String, SourceAdapter> adapters() {
        return adapters;
    }

    /** Runs queued syncs one after another until none is left. Returns how many ran. */
    int runQueued() {
        int ran = 0;
        while (true) {
            var claimed = runs.claimNext(clock.instant());
            if (claimed.isEmpty()) {
                return ran;
            }
            run(claimed.get());
            ran++;
        }
    }

    /** Runs one claimed run to SUCCEEDED or FAILED. */
    void run(SyncRuns.Run run) {
        Instant started = run.startedAt() != null ? run.startedAt() : clock.instant();
        SourceAdapter adapter = adapters.get(run.source());
        try {
            if (adapter == null) {
                throw new IllegalStateException("No adapter for source " + run.source());
            }
            SourceAdapter.Fetch fetch = adapter.fetch();
            SyncRuns.Counts counts = engine.apply(run.source(), fetch, run.id(), started);
            if (runs.succeed(run.id(), counts, clock.instant())) {
                log.info("Sync of {} succeeded: {}", run.source(), counts);
            } else {
                log.error("Sync of {} finished after it was failed as stuck ({}); raise stuck-after above the "
                        + "source's longest run. Its changes are applied: {}", run.source(), properties.stuckAfter(), counts);
            }
        } catch (RuntimeException e) {
            int stale = directory.markSourceStale(run.source(), started);
            runs.fail(run.id(), message(e), null, stale, clock.instant());
            log.warn("Sync of {} failed; {} listings marked stale", run.source(), stale, e);
        }
    }

    /**
     * The periodic check: runs whose worker died are failed (their source's listings go stale), and listings no
     * successful run has confirmed within their source's max age are marked stale. Returns how many listings it
     * marked.
     */
    int checkStale() {
        Instant now = clock.instant();
        int marked = 0;
        for (SyncRuns.Run stuck : runs.stuck(now.minus(properties.stuckAfter()))) {
            int stale = directory.markSourceStale(stuck.source(), stuck.startedAt());
            runs.fail(stuck.id(), "The worker stopped before the run finished", null, stale, now);
            log.warn("Sync of {} was stuck since {}; marked failed, {} listings stale", stuck.source(),
                    stuck.startedAt(), stale);
            marked += stale;
        }
        for (SourceAdapter adapter : adapters.values()) {
            int stale = directory.markSourceStale(adapter.source(), now.minus(adapter.api().maxAge()));
            if (stale > 0) {
                log.warn("{} listings from {} not confirmed within {}: marked stale", stale, adapter.source(),
                        adapter.api().maxAge());
            }
            marked += stale;
        }
        return marked;
    }

    private static String message(RuntimeException e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }
}
