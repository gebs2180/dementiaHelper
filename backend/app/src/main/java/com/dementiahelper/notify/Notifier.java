package com.dementiahelper.notify;

import com.dementiahelper.identity.Users;
import com.dementiahelper.notify.EmailOutbox.Status;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Queues an email, in the caller's transaction; the outbox worker sends it. Families have no accounts, so emails go
 * to admins and reviewers ({@link #queueToUser}) or to an address someone gave for one reply ({@link #queueToAddress}).
 * Every email is stored: one with no address, or queued while sending is off, is stored as skipped with that reason.
 *
 * <p>{@code kind} names what the email is (e.g. {@code REVIEW_DIGEST}), so its rows can be found again;
 * {@code dedupeKey} makes queueing the same email twice a no-op.
 */
@Service
public class Notifier {

    static final String NO_EMAIL = "no email on file";
    static final String SENDING_OFF = "sending is off";

    private static final Logger log = LoggerFactory.getLogger(Notifier.class);

    private final EmailOutbox outbox;
    private final Users users;
    private final EmailProperties properties;

    Notifier(EmailOutbox outbox, Users users, EmailProperties properties) {
        this.outbox = outbox;
        this.users = users;
        this.properties = properties;
    }

    /** To an admin or reviewer's login email. Returns whether it was queued; false if this dedupe key already was. */
    public boolean queueToUser(String dedupeKey, String kind, UUID userId, UUID subjectId, EmailContent content, Instant now) {
        String email = blankToNull(users.email(userId));
        return store(dedupeKey, kind, userId, email, subjectId, content, now);
    }

    /** To an address that belongs to no user. Returns whether it was queued; false if this dedupe key already was. */
    public boolean queueToAddress(String dedupeKey, String kind, String email, UUID subjectId, EmailContent content, Instant now) {
        return store(dedupeKey, kind, null, blankToNull(email), subjectId, content, now);
    }

    /** The one place that decides an email is skipped: no address means no email, and so does sending being off. */
    private boolean store(String dedupeKey, String kind, UUID userId, String email, UUID subjectId, EmailContent content, Instant now) {
        Status status = Status.PENDING;
        String reason = null;
        if (email == null) {
            status = Status.SKIPPED;
            reason = NO_EMAIL;
        } else if (!properties.enabled()) {
            status = Status.SKIPPED;
            reason = SENDING_OFF;
        }
        boolean queued = outbox.queue(new EmailOutbox.New(dedupeKey, kind, userId, email, subjectId, content, status, reason, now, now));
        if (queued) {
            // The key names the kind and ids only: no address, no content.
            log.info("Email {} {}{}", dedupeKey, status, reason == null ? "" : " (" + reason + ")");
        }
        return queued;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
