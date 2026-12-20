package ua.uateacher.service.model;

import java.util.UUID;
import lombok.Builder;

/** A dead-lettered broker message as the listener read it. */
@Builder
public record IncomingDeadLetter(
        UUID messageId, String type, String exchange, String routingKey, String queue, String reason, String body) {}
