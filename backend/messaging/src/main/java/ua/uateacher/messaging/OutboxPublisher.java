package ua.uateacher.messaging;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;

/**
 * Publishes envelopes through the transactional outbox: the message is stored with the caller's transaction
 * and sent to RabbitMQ only after commit (ARCH-01 §2.2 rule 3). Producers build on it; payloads are thin and
 * contain no personal content (D-47).
 */
@Component
@RequiredArgsConstructor
public class OutboxPublisher {
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    public IntegrationMessage event(
            String type,
            String aggregateType,
            UUID aggregateId,
            Integer aggregateVersion,
            Map<String, Object> payload) {
        return publish(
                IntegrationMessage.Kind.EVENT,
                type,
                new IntegrationMessage.Aggregate(aggregateType, aggregateId, aggregateVersion),
                payload);
    }

    public IntegrationMessage job(String type, String aggregateType, UUID aggregateId, Map<String, Object> payload) {
        return publish(
                IntegrationMessage.Kind.JOB,
                type,
                new IntegrationMessage.Aggregate(aggregateType, aggregateId, null),
                payload);
    }

    private IntegrationMessage publish(
            IntegrationMessage.Kind kind,
            String type,
            IntegrationMessage.Aggregate aggregate,
            Map<String, Object> payload) {
        var ctx = RequestContext.require();
        var message = new IntegrationMessage(
                Ids.next(),
                type,
                1,
                clock.instant(),
                ctx.householdId(),
                ctx.actor(),
                ctx.correlationId(),
                null,
                aggregate,
                payload,
                kind);
        publisher.publishEvent(message);
        return message;
    }
}
