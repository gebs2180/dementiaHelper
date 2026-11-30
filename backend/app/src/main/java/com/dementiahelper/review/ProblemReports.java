package com.dementiahelper.review;

import com.dementiahelper.api.ApiException;
import com.dementiahelper.directory.Directory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Report a problem" on a listing. Anonymous: a report holds the listing, a reason and optional text, nothing about
 * who sent it. Reviewers confirm or dismiss reports; confirming doesn't change the listing by itself (the reviewer
 * proposes the fix or the retirement, or the admin makes it).
 */
@Service
public class ProblemReports {

    public enum Reason { WRONG_PHONE, WRONG_ADDRESS, WRONG_HOURS, CLOSED, OTHER }

    public enum Status { OPEN, CONFIRMED, DISMISSED }

    public enum Error { NOT_FOUND, NOT_OPEN, INVALID }

    /** A report as reviewers see it, with the listing's name so the queue reads without a second call. */
    public record Report(UUID id, UUID resourceId, String resourceName, Reason reason, String details, Status status,
                         Instant createdAt, UUID resolvedBy, Instant resolvedAt, String resolutionNote) {
    }

    private final JdbcClient jdbc;
    private final Directory directory;

    ProblemReports(JdbcClient jdbc, Directory directory) {
        this.jdbc = jdbc;
        this.directory = directory;
    }

    /** Files a report on a listing families can see; 404 for anything else. */
    @Transactional
    public void report(UUID resourceId, Reason reason, String details) {
        if (!directory.isShown(resourceId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, Error.NOT_FOUND, "We couldn't find that listing.");
        }
        String text = details == null || details.isBlank() ? null : details.strip();
        jdbc.sql("""
                        insert into problem_report (id, resource_id, reason, details, status, created_at)
                        values (:id, :resourceId, :reason, :details, 'OPEN', :now)
                        """)
                .param("id", UUID.randomUUID())
                .param("resourceId", resourceId)
                .param("reason", reason.name())
                .param("details", text, Types.VARCHAR)
                .param("now", Timestamp.from(Instant.now()))
                .update();
    }

    /** Open reports oldest first, or resolved ones newest first. */
    @Transactional(readOnly = true)
    public List<Report> list(Status status, int limit) {
        Status s = status == null ? Status.OPEN : status;
        String order = s == Status.OPEN ? "created_at asc, id" : "resolved_at desc, id";
        List<Report> rows = jdbc.sql("select * from problem_report where status = :status order by " + order + " limit :limit")
                .param("status", s.name())
                .param("limit", Math.clamp(limit, 1, 500))
                .query((rs, n) -> row(rs)).list();
        return withNames(rows);
    }

    /** Confirms or dismisses an open report; 409 if someone already resolved it. */
    @Transactional
    public Report resolve(UUID id, Status status, String note, UUID by) {
        if (status == null || status == Status.OPEN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, Error.INVALID, "status must be CONFIRMED or DISMISSED");
        }
        int updated = jdbc.sql("""
                        update problem_report set status = :status, resolved_by = :by, resolved_at = now(),
                          resolution_note = :note
                        where id = :id and status = 'OPEN'
                        """)
                .param("status", status.name())
                .param("by", by)
                .param("note", note == null || note.isBlank() ? null : note.strip(), Types.VARCHAR)
                .param("id", id)
                .update();
        Report report = find(id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.CONFLICT, Error.NOT_OPEN, "This report was already resolved.");
        }
        return report;
    }

    private Report find(UUID id) {
        return jdbc.sql("select * from problem_report where id = :id").param("id", id)
                .query((rs, n) -> row(rs)).optional()
                .map(r -> withNames(List.of(r)).getFirst())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, Error.NOT_FOUND, "We couldn't find that report."));
    }

    /** Adds each report's listing name, in one query for the whole list. */
    private List<Report> withNames(List<Report> reports) {
        Map<UUID, String> names = directory.names(reports.stream().map(Report::resourceId).distinct().toList());
        return reports.stream()
                .map(r -> new Report(r.id(), r.resourceId(), names.get(r.resourceId()), r.reason(), r.details(),
                        r.status(), r.createdAt(), r.resolvedBy(), r.resolvedAt(), r.resolutionNote()))
                .toList();
    }

    private static Report row(ResultSet rs) throws SQLException {
        return new Report(
                rs.getObject("id", UUID.class),
                rs.getObject("resource_id", UUID.class),
                null,
                Reason.valueOf(rs.getString("reason")),
                rs.getString("details"),
                Status.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                rs.getObject("resolved_by", UUID.class),
                instant(rs, "resolved_at"),
                rs.getString("resolution_note"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }
}
