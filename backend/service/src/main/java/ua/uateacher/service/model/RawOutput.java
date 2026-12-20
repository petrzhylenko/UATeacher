package ua.uateacher.service.model;

import java.util.List;
import java.util.UUID;
import lombok.Builder;

/** One raw model output, kept in Mongo for audit and debugging (OQ-8). */
@Builder
public record RawOutput(
        UUID householdId,
        String kind,
        String ownerType,
        UUID ownerId,
        String promptVersion,
        UUID invocationId,
        String rawOutput,
        boolean accepted,
        List<String> violations) {}
