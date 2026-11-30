package com.dementiahelper.ingest;

import com.dementiahelper.api.ApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sync queue, in Postgres ({@code sync_run}): a run is QUEUED, claimed by one worker (RUNNING, with
 * {@code FOR UPDATE SKIP LOCKED} so two instances never take the same run), then SUCCEEDED or FAILED with its counts.
 */
@Component
class SyncRuns {

    enum Status { QUEUED, RUNNING, SUCCEEDED, FAILED }

    /** Codes the web app can branch on. */
    enum Error { UNKNOWN_SOURCE, ALREADY_QUEUED }

    /**
     * One run.
     *
     * @param fetched     source records read
     * @param created     new listings that went live
     * @param updated     listings changed by the source
     * @param unchanged   listings the source confirmed as they are
     * @param proposed    changes sent to the review queue instead
     * @param skipped     records left out: outside the pilot, not dementia-related, or failing validation
     * @param markedStale listings marked stale because this run failed
     */
    record Run(UUID id, String source, Status status, Instant queuedAt, Instant startedAt, Instant finishedAt,
               int fetched, int created, int updated, int unchanged, int proposed, int skipped, int markedStale,
               String error) {
    }

    /** What a run did. */
    record Counts(int fetched, int created, int updated, int unchanged, int proposed, int skipped) {
    }

    private final JdbcClient jdbc;

    SyncRuns(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Queues a run of {@code source}. 409 if one is already queued or running. */
    @Transactional
    Run queue(String source, Instant now) {
        boolean known = jdbc.sql("select count(*) from source where code = :code and kind = 'API'").param("code", source)
                .query(Integer.class).single() > 0;
        if (!known) {
            throw new ApiException(HttpStatus.NOT_FOUND, Error.UNKNOWN_SOURCE, "There is no synced source called " + source);
        }
        // Serializes queueing per source, so two schedulers can't both queue one.
        jdbc.sql("select pg_advisory_xact_lock(hashtext('sync_run:' || :source))").param("source", source).query().singleValue();
        boolean active = jdbc.sql("select count(*) from sync_run where source = :source and status in ('QUEUED', 'RUNNING')")
                .param("source", source).query(Integer.class).single() > 0;
        if (active) {
            throw new ApiException(HttpStatus.CONFLICT, Error.ALREADY_QUEUED, "A sync of " + source + " is already queued or running.");
        }
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into sync_run (id, source, status, queued_at) values (:id, :source, 'QUEUED', :now)")
                .param("id", id).param("source", source).param("now", Timestamp.from(now)).update();
        return get(id);
    }

    /** Claims the oldest queued run, if any, and marks it running. */
    @Transactional
    Optional<Run> claimNext(Instant now) {
        return jdbc.sql("""
                        update sync_run set status = 'RUNNING', started_at = :now
                        where id = (select id from sync_run where status = 'QUEUED' order by queued_at
                                    limit 1 for update skip locked)
                        returning *
                        """)
                .param("now", Timestamp.from(now))
                .query((rs, n) -> run(rs)).optional();
    }

    /** Marks a running run succeeded. False if it was no longer RUNNING (failed as stuck meanwhile). */
    @Transactional
    boolean succeed(UUID id, Counts c, Instant now) {
        return jdbc.sql("""
                        update sync_run set status = 'SUCCEEDED', finished_at = :now, fetched = :fetched,
                          created = :created, updated = :updated, unchanged = :unchanged, proposed = :proposed,
                          skipped = :skipped, error = null
                        where id = :id and status = 'RUNNING'
                        """)
                .param("id", id).param("now", Timestamp.from(now))
                .param("fetched", c.fetched()).param("created", c.created()).param("updated", c.updated())
                .param("unchanged", c.unchanged()).param("proposed", c.proposed()).param("skipped", c.skipped())
                .update() > 0;
    }

    /** Marks a run failed with what went wrong; counts so far (may be null) are kept. */
    @Transactional
    void fail(UUID id, String error, Counts c, int markedStale, Instant now) {
        Counts counts = c == null ? new Counts(0, 0, 0, 0, 0, 0) : c;
        jdbc.sql("""
                        update sync_run set status = 'FAILED', finished_at = :now, error = :error,
                          marked_stale = :markedStale, fetched = :fetched, created = :created, updated = :updated,
                          unchanged = :unchanged, proposed = :proposed, skipped = :skipped
                        where id = :id and status in ('QUEUED', 'RUNNING')
                        """)
                .param("id", id).param("now", Timestamp.from(now))
                .param("error", error == null ? "Failed" : error.length() > 2000 ? error.substring(0, 2000) : error, Types.VARCHAR)
                .param("markedStale", markedStale)
                .param("fetched", counts.fetched()).param("created", counts.created()).param("updated", counts.updated())
                .param("unchanged", counts.unchanged()).param("proposed", counts.proposed()).param("skipped", counts.skipped())
                .update();
    }

    /** Runs still RUNNING since before {@code startedBefore}: their worker died. */
    @Transactional(readOnly = true)
    List<Run> stuck(Instant startedBefore) {
        return jdbc.sql("select * from sync_run where status = 'RUNNING' and started_at < :before")
                .param("before", Timestamp.from(startedBefore))
                .query((rs, n) -> run(rs)).list();
    }

    /** The source's most recent finished run. */
    @Transactional(readOnly = true)
    Optional<Run> lastFinished(String source) {
        return jdbc.sql("""
                        select * from sync_run where source = :source and status in ('SUCCEEDED', 'FAILED')
                        order by finished_at desc limit 1
                        """)
                .param("source", source).query((rs, n) -> run(rs)).optional();
    }

    /** Recent runs, newest first, of one source or all. */
    @Transactional(readOnly = true)
    List<Run> list(String source, int limit) {
        return jdbc.sql("""
                        select * from sync_run where (cast(:source as text) is null or source = :source)
                        order by queued_at desc, id limit :limit
                        """)
                .param("source", source, Types.VARCHAR)
                .param("limit", Math.clamp(limit, 1, 200))
                .query((rs, n) -> run(rs)).list();
    }

    @Transactional(readOnly = true)
    Run get(UUID id) {
        return jdbc.sql("select * from sync_run where id = :id").param("id", id).query((rs, n) -> run(rs)).single();
    }

    private static Run run(ResultSet rs) throws SQLException {
        return new Run(
                rs.getObject("id", UUID.class),
                rs.getString("source"),
                Status.valueOf(rs.getString("status")),
                instant(rs, "queued_at"),
                instant(rs, "started_at"),
                instant(rs, "finished_at"),
                rs.getInt("fetched"),
                rs.getInt("created"),
                rs.getInt("updated"),
                rs.getInt("unchanged"),
                rs.getInt("proposed"),
                rs.getInt("skipped"),
                rs.getInt("marked_stale"),
                rs.getString("error"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }
}
