package com.dementiahelper.notify;

import static org.assertj.core.api.Assertions.assertThat;

import com.dementiahelper.TestcontainersConfiguration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Queueing through {@link Notifier} and sending through the outbox, against a fake Resend. */
@SpringBootTest(properties = {
        "dementiahelper.notify.email.enabled=true",
        "dementiahelper.notify.email.api-key=re_test_key",
        // The test sends by hand; the scheduled pass would race it.
        "dementiahelper.notify.email.poll-interval=1h"})
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class NotifyFlowTest {

    private static final FakeResend RESEND = new FakeResend();

    @DynamicPropertySource
    static void resend(DynamicPropertyRegistry registry) {
        registry.add("dementiahelper.notify.email.base-url", () -> RESEND.url().toString());
    }

    @AfterAll
    static void stop() {
        RESEND.close();
    }

    @Autowired
    private Notifier notifier;

    @Autowired
    private EmailSender sender;

    @Autowired
    private JdbcClient jdbc;

    private static EmailContent content() {
        return EmailContent.of("3 changes to review", java.util.List.of("Three changes are waiting."), "Open review",
                "http://localhost:5173/review", "You get this because you review listings.");
    }

    private String status(String dedupeKey) {
        return jdbc.sql("select status || coalesce(':' || status_reason, '') from email_message where dedupe_key = ?")
                .param(dedupeKey).query(String.class).single();
    }

    @Test
    void aQueuedEmailIsSentOnceWithItsRowIdAsTheIdempotencyKey() {
        String key = "TEST:" + UUID.randomUUID();
        assertThat(notifier.queueToAddress(key, "TEST", "reviewer@example.com", null, content(), Instant.now())).isTrue();
        assertThat(notifier.queueToAddress(key, "TEST", "reviewer@example.com", null, content(), Instant.now())).isFalse();

        assertThat(sender.sendDue(Instant.now())).isEqualTo(1);
        assertThat(sender.sendDue(Instant.now())).isZero();

        assertThat(status(key)).isEqualTo("SENT");
        var sent = RESEND.requestsTo("reviewer@example.com");
        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst().field("subject")).isEqualTo("3 changes to review");
        String id = jdbc.sql("select id::text from email_message where dedupe_key = ?").param(key).query(String.class).single();
        assertThat(sent.getFirst().idempotencyKey()).isEqualTo(id);
    }

    @Test
    void aUserWithNoEmailIsSkippedNotSent() {
        String key = "TEST:" + UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        // The identity provider shared no email for this reviewer.
        jdbc.sql("insert into app_user (id, subject, created_at) values (?, ?, now())").params(userId, "auth0|" + userId).update();
        assertThat(notifier.queueToUser(key, "TEST", userId, null, content(), Instant.now())).isTrue();

        assertThat(status(key)).isEqualTo("SKIPPED:" + Notifier.NO_EMAIL);
    }

    @Test
    void aRefusedEmailFailsForGood() {
        String key = "TEST:" + UUID.randomUUID();
        notifier.queueToAddress(key, "TEST", "refused@example.com", null, content(), Instant.now());
        RESEND.answerNext(422, "{\"name\":\"validation_error\"}");

        sender.sendDue(Instant.now());

        assertThat(status(key)).startsWith("FAILED");
    }

    @Test
    void anEmailLeftSendingIsPutBackUntilItsTriesAreUsedUp() {
        String fresh = "TEST:" + UUID.randomUUID();
        String spent = "TEST:" + UUID.randomUUID();
        // Far in the future, so the other tests' sendDue passes don't claim them.
        Instant later = Instant.now().plusSeconds(86_400);
        notifier.queueToAddress(fresh, "TEST", "stuck@example.com", null, content(), later);
        notifier.queueToAddress(spent, "TEST", "stuck@example.com", null, content(), later);
        // As a worker that stopped mid-send would leave them, an hour ago.
        jdbc.sql("update email_message set status = 'SENDING', attempts = 1, updated_at = now() - interval '1 hour' where dedupe_key = ?")
                .param(fresh).update();
        jdbc.sql("update email_message set status = 'SENDING', attempts = 8, updated_at = now() - interval '1 hour' where dedupe_key = ?")
                .param(spent).update();

        sender.sendDue(Instant.now());

        assertThat(status(fresh)).isEqualTo("PENDING");
        assertThat(status(spent)).isEqualTo("FAILED:Gave up after 8 tries");
    }
}
