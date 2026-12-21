package ua.uateacher.messaging;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import ua.uateacher.common.domain.Actor;

/**
 * The message envelope of ARCH-07 §3. Published in-process inside the producer's transaction, stored in the
 * Spring Modulith publication registry (outbox) and sent to RabbitMQ after commit: events go to the
 * {@code uat.events} exchange, jobs to {@code uat.jobs}, with the routing key = {@code type}.
 */
public record IntegrationMessage(
        UUID id,
        String type,
        int version,
        Instant occurredAt,
        UUID householdId,
        Actor actor,
        UUID correlationId,
        UUID causationId,
        Aggregate aggregate,
        Map<String, Object> payload,
        Kind kind) {

    public enum Kind {
        EVENT,
        JOB
    }

    public record Aggregate(String type, UUID id, Integer version) {}

    @JsonIgnore
    public String exchange() {
        return kind == Kind.JOB ? Topology.JOBS : Topology.EVENTS;
    }

    /** A payload value as UUID (payload values travel as strings). */
    public UUID payloadId(String key) {
        Object v = Objects.isNull(payload) ? null : payload.get(key);
        return Objects.isNull(v) ? null : UUID.fromString(v.toString());
    }
}
