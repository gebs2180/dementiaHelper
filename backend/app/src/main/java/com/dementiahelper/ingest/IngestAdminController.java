package com.dementiahelper.ingest;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sync status for admins (/api/admin/**, ADMIN): each source's schedule and last run, run history, run now. */
@RestController
class IngestAdminController {

    /**
     * One synced source.
     *
     * @param cron       when a sync is queued, in America/New_York
     * @param maxAge     its listings go stale if no successful run confirms them for this long
     * @param lastRun    its most recent finished run; empty if it never ran
     * @param activeRun  a run queued or running now; empty if none
     */
    record SourceStatus(String source, String cron, Duration maxAge, SyncRuns.Run lastRun, SyncRuns.Run activeRun) {
    }

    private final SyncWorker worker;
    private final SyncRuns runs;

    IngestAdminController(SyncWorker worker, SyncRuns runs) {
        this.worker = worker;
        this.runs = runs;
    }

    @GetMapping("/api/admin/ingest/sources")
    List<SourceStatus> sources() {
        return worker.adapters().values().stream()
                .sorted(Comparator.comparing(SourceAdapter::source))
                .map(a -> new SourceStatus(a.source(), a.api().cron(), a.api().maxAge(),
                        runs.lastFinished(a.source()).orElse(null),
                        runs.list(a.source(), 5).stream()
                                .filter(r -> r.status() == SyncRuns.Status.QUEUED || r.status() == SyncRuns.Status.RUNNING)
                                .findFirst().orElse(null)))
                .toList();
    }

    @GetMapping("/api/admin/ingest/runs")
    List<SyncRuns.Run> listRuns(@RequestParam(required = false) String source,
                                @RequestParam(defaultValue = "50") int limit) {
        return runs.list(source, limit);
    }

    /** Queues a run now; the worker picks it up within a minute. 409 if one is already queued or running. */
    @PostMapping("/api/admin/ingest/sources/{source}/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    SyncRuns.Run queueRun(@PathVariable String source) {
        return runs.queue(source, Instant.now());
    }
}
