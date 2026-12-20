package ua.uateacher.common.dto;

import java.time.Instant;
import java.util.UUID;

/** A message that failed after retries (admin view). */
public record DeadLetterResponse(
        UUID id,
        UUID messageId,
        String type,
        String exchange,
        String routingKey,
        String queue,
        String reason,
        String body,
        String status,
        Instant receivedAt) {}
