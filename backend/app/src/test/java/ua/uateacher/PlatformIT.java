package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.Buckets;
import ua.uateacher.common.domain.MediaKind;
import ua.uateacher.common.domain.Retention;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Hashes;
import ua.uateacher.messaging.OutboxPublisher;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.MediaService;
import ua.uateacher.support.IntegrationTest;

/** S-01.4–S-01.6: audit chain, media storage and retention, outbox / inbox / dead letters. */
@IntegrationTest
class PlatformIT {
    @Autowired
    AuditService audit;

    @Autowired
    MediaService media;

    @Autowired
    S3Client s3;

    @Autowired
    OutboxPublisher outbox;

    @Autowired
    InboxService inbox;

    @Autowired
    RabbitTemplate rabbit;

    @Autowired
    RabbitAdmin admin;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MockMvcTester mvc;

    UUID household;

    RequestContext.Context ctx;

    @BeforeEach
    void context() {
        household = UUID.randomUUID();
        ctx = new RequestContext.Context(Actor.system("test"), household, UUID.randomUUID());
    }

    /** Runs the body as the test household's system actor, as a request or a consumed message would. */
    private <T> T as(java.util.function.Supplier<T> body) {
        return RequestContext.callAs(ctx, body::get);
    }

    @Test
    void auditLogIsAppendOnlyAndTamperingIsDetected() {
        UUID first = as(() ->
                audit.record(new AuditEntry("TEST_ONE", "Thing", UUID.randomUUID(), Map.of("b", 2, "a", 1), null)));
        as(() -> audit.record(new AuditEntry("TEST_TWO", "Thing", UUID.randomUUID(), Map.of(), "because")));
        assertThat(audit.verify(household).ok()).isTrue();
        assertThat(audit.verify(household).checked()).isEqualTo(2);

        assertThatThrownBy(() -> jdbc.sql("UPDATE platform.audit_log SET action = 'X' WHERE id = :id")
                        .param("id", first)
                        .update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM platform.audit_log WHERE id = :id")
                        .param("id", first)
                        .update())
                .hasMessageContaining("append-only");

        tx.executeWithoutResult(s -> {
            jdbc.sql("ALTER TABLE platform.audit_log DISABLE TRIGGER USER").update();
            jdbc.sql("UPDATE platform.audit_log SET details = '{\"a\":9}' WHERE id = :id")
                    .param("id", first)
                    .update();
            jdbc.sql("ALTER TABLE platform.audit_log ENABLE TRIGGER USER").update();
        });
        var check = audit.verify(household);
        assertThat(check.ok()).isFalse();
        assertThat(check.broken()).contains(first);
    }

    @Test
    void mediaRoundTripAndRawMediaPurge() {
        byte[] bytes = "аудіо".getBytes(StandardCharsets.UTF_8);
        var kept = media.put(
                household,
                Actor.system("test"),
                MediaKind.REPORT,
                Buckets.REPORTS,
                household + "/r.txt",
                "text/plain",
                bytes,
                Retention.PERMANENT);
        var raw = media.put(
                household,
                Actor.system("test"),
                MediaKind.AUDIO_READING,
                Buckets.MEDIA_RAW,
                household + "/a.ogg",
                "audio/ogg",
                bytes,
                Retention.RAW_MEDIA_30D);
        assertThat(media.read(kept)).isEqualTo(bytes);
        assertThat(kept.getSha256()).isEqualTo(Hashes.sha256(bytes));
        assertThat(raw.getDeleteAfter()).isNotNull();
        assertThat(kept.getDeleteAfter()).isNull();

        jdbc.sql("UPDATE platform.media_asset SET delete_after = now() - interval '1 day' WHERE id = :id")
                .param("id", raw.getId())
                .update();
        assertThat(media.purgeExpired()).isGreaterThanOrEqualTo(1);
        assertThat(media.find(raw.getId()).orElseThrow().getDeletedAt()).isNotNull();
        assertThatThrownBy(() -> s3.getObject(r -> r.bucket(raw.getBucket()).key(raw.getObjectKey())))
                .isInstanceOf(NoSuchKeyException.class);
        assertThat(media.read(kept)).isEqualTo(bytes);
        assertThat(jdbc.sql(
                                "SELECT count(*) FROM platform.audit_log WHERE household_id = :h AND action = 'MEDIA_PURGED'")
                        .param("h", household)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void outboxPublishesOnlyAfterCommit() {
        String queue = "test.outbox." + UUID.randomUUID();
        admin.declareQueue(new Queue(queue, true, false, false)); // RabbitMQ 4 rejects transient non-exclusive queues
        admin.declareBinding(BindingBuilder.bind(new Queue(queue))
                .to(new TopicExchange(Topology.EVENTS))
                .with("test.#"));
        UUID committed = UUID.randomUUID();
        as(() -> tx.execute(s ->
                outbox.event("test.thing.happened", "Thing", committed, 1, Map.of("thingId", committed.toString()))));
        try {
            as(() -> tx.execute(s -> {
                outbox.event("test.thing.happened", "Thing", UUID.randomUUID(), 1, Map.of("rolledBack", true));
                throw new IllegalStateException("rollback");
            }));
        } catch (IllegalStateException expected) {
            // rolled back
        }
        var received = rabbit.receive(queue, 10_000);
        assertThat(received).isNotNull();
        var body = JsonMapper.shared().readTree(received.getBody());
        assertThat(body.path("type").asString()).isEqualTo("test.thing.happened");
        assertThat(body.at("/aggregate/id").asString()).isEqualTo(committed.toString());
        assertThat(body.path("householdId").asString()).isEqualTo(household.toString());
        assertThat(received.getMessageProperties().getHeaders()).containsKeys("x-message-id", "x-type");
        assertThat(rabbit.receive(queue, 1_500))
                .as("the rolled-back event is never sent")
                .isNull();
        admin.deleteQueue(queue);
    }

    @Test
    void inboxRecordsEachMessageOnce() {
        UUID id = UUID.randomUUID();
        assertThat(inbox.firstTime("test-consumer", id)).isTrue();
        assertThat(inbox.firstTime("test-consumer", id)).isFalse();
        assertThat(inbox.firstTime("other-consumer", id)).isTrue();
        assertThat(inbox.processed("test-consumer", id)).isTrue();
    }

    @Test
    void deadLettersAreStoredAndCanBeDiscarded() throws Exception {
        String type = "test.dead." + UUID.randomUUID();
        rabbit.send(
                Topology.DLX,
                "",
                MessageBuilder.withBody("{\"x\":1}".getBytes())
                        .setHeader("x-type", type)
                        .build());
        await().atMost(Duration.ofSeconds(10))
                .until(() -> jdbc.sql("SELECT count(*) FROM platform.dead_letter WHERE type = :t")
                                .param("t", type)
                                .query(Integer.class)
                                .single()
                        == 1);
        String id = jdbc.sql("SELECT id::text FROM platform.dead_letter WHERE type = :t")
                .param("t", type)
                .query(String.class)
                .single();
        assertThat(mvc.get().uri("/api/parent/admin/dead-letters?status=NEW"))
                .hasStatusOk()
                .bodyText()
                .contains(type);
        assertThat(mvc.post().uri("/api/parent/admin/dead-letters/{id}/discard", id))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.post().uri("/api/parent/admin/dead-letters/{id}/discard", id))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void problemDetailsAreStable() {
        assertThat(mvc.get().uri("/api/parent/curriculum-versions/{id}", UUID.randomUUID()))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType("application/problem+json")
                .bodyJson()
                .satisfies(j -> {
                    assertThat(j).extractingPath("$.code").isEqualTo("NOT_FOUND");
                    assertThat(j).extractingPath("$.type").isEqualTo("urn:uateacher:problem:not-found");
                    assertThat(j).extractingPath("$.correlationId").isNotNull();
                });
        assertThat(mvc.get().uri("/api/parent/curriculum-versions/not-a-uuid"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("MALFORMED_REQUEST");
        // student paths do not exist on the parent connector (ARCH-06 §2)
        assertThat(mvc.get().uri("/api/student/today")).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** Constraints and enums of the OpenAPI contract are enforced on parameters (D-99). */
    @Test
    void contractParametersAreValidated() {
        assertThat(mvc.get().uri("/api/parent/document-versions/{id}/proposals?size=900", UUID.randomUUID()))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(j -> {
                    assertThat(j).extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
                    assertThat(j).extractingPath("$.errors[0].field").isEqualTo("size");
                    assertThat(j).extractingPath("$.errors[0].code").isEqualTo("OUT_OF_RANGE");
                });
        assertThat(mvc.get().uri("/api/parent/admin/dead-letters?status=NOPE"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(j -> {
                    assertThat(j).extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
                    assertThat(j).extractingPath("$.errors[0].field").isEqualTo("status");
                    assertThat(j).extractingPath("$.errors[0].code").isEqualTo("UNKNOWN");
                });
    }
}
