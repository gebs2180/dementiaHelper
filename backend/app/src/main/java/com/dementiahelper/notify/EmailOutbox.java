package com.dementiahelper.notify;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The email_message table: every email, queued, sent or not. Joins the caller's transaction when there is one. */
@Repository
class EmailOutbox {

    enum Status { PENDING, SENDING, SENT, FAILED, SKIPPED, CANCELLED }

    /** A new email. {@code sendAt} is when it's due; a reminder's is in the future. */
    record New(String dedupeKey, String kind, UUID recipientUserId, String recipientEmail, UUID subjectId,
               EmailContent content, Status status, String statusReason, Instant sendAt, Instant createdAt) {
    }

    /** A row claimed for sending. {@code attempts} counts this one. */
    record Claimed(UUID id, String dedupeKey, String kind, String recipientEmail, UUID subjectId, String subject, String html,
                   String text, int attempts) {
    }

    private final JdbcClient jdbc;

    EmailOutbox(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Stores it unless an email with its dedupe key already is. Returns whether it was stored. */
    boolean queue(New e) {
        return jdbc.sql("""
                        insert into email_message (id, dedupe_key, kind, recipient_user_id, recipient_email, subject_id,
                          subject, html_body, text_body, status, status_reason, attempts, next_attempt_at, created_at, updated_at)
                        values (:id, :key, :kind, :user, :email, :about, :subject, :html, :text, :status, :reason, 0,
                          :sendAt, :createdAt, :createdAt)
                        on conflict (dedupe_key) do nothing
                        """)
                .param("id", UUID.randomUUID())
                .param("key", e.dedupeKey())
                .param("kind", e.kind())
                .param("user", e.recipientUserId())
                .param("email", e.recipientEmail())
                .param("about", e.subjectId())
                .param("subject", e.content().subject())
                .param("html", e.content().html())
                .param("text", e.content().text())
                .param("status", e.status().name())
                .param("reason", e.statusReason())
                .param("sendAt", ts(e.sendAt()))
                .param("createdAt", ts(e.createdAt()))
                .update() == 1;
    }

    /**
     * Marks up to {@code limit} due emails SENDING and returns them, in one statement. Rows another worker holds are
     * skipped, so two workers never send the same row.
     */
    List<Claimed> claim(Instant now, int limit) {
        return jdbc.sql("""
                        update email_message set status = 'SENDING', attempts = attempts + 1, updated_at = :now
                        where id in (select id from email_message where status = 'PENDING' and next_attempt_at <= :now
                                     order by next_attempt_at limit :limit for update skip locked)
                        returning id, dedupe_key, kind, recipient_email, subject_id, subject, html_body, text_body, attempts
                        """)
                .param("now", ts(now))
                .param("limit", limit)
                .query(EmailOutbox::claimed)
                .list();
    }

    /**
     * Puts back emails left SENDING by a worker that stopped mid-send. Sending one again is safe: Resend answers a repeated
     * idempotency key with the first send. One that has used up its tries is failed instead, so an email that keeps
     * stopping the worker isn't retried forever.
     */
    int releaseStuck(Instant before, int maxAttempts) {
        jdbc.sql("""
                        update email_message set status = 'FAILED', status_reason = 'Gave up after ' || attempts || ' tries',
                          last_error = 'Left sending', updated_at = :before
                        where status = 'SENDING' and updated_at < :before and attempts >= :max
                        """)
                .param("before", ts(before)).param("max", maxAttempts)
                .update();
        return jdbc.sql("update email_message set status = 'PENDING', updated_at = :before where status = 'SENDING' and updated_at < :before")
                .param("before", ts(before))
                .update();
    }

    void sent(UUID id, String providerId, Instant now) {
        jdbc.sql("""
                        update email_message set status = 'SENT', provider_id = :provider, sent_at = :now, updated_at = :now, last_error = null
                        where id = :id
                        """)
                .param("id", id).param("provider", providerId).param("now", ts(now))
                .update();
    }

    void retry(UUID id, String error, Instant next, Instant now) {
        jdbc.sql("update email_message set status = 'PENDING', last_error = :error, next_attempt_at = :next, updated_at = :now where id = :id")
                .param("id", id).param("error", error).param("next", ts(next)).param("now", ts(now))
                .update();
    }

    void failed(UUID id, String reason, String error, Instant now) {
        jdbc.sql("update email_message set status = 'FAILED', status_reason = :reason, last_error = :error, updated_at = :now where id = :id")
                .param("id", id).param("reason", reason).param("error", error).param("now", ts(now))
                .update();
    }

    private static Claimed claimed(ResultSet rs, int n) throws SQLException {
        return new Claimed(rs.getObject("id", UUID.class), rs.getString("dedupe_key"), rs.getString("kind"),
                rs.getString("recipient_email"), rs.getObject("subject_id", UUID.class), rs.getString("subject"), rs.getString("html_body"),
                rs.getString("text_body"), rs.getInt("attempts"));
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.from(i);
    }
}
