package ua.uateacher.common.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** An extraction proposal under parent review (CT1). */
public record ProposalResponse(
        UUID id,
        String type,
        int ordinal,
        String status,
        JsonNode payload,
        JsonNode editedPayload,
        int sourcePage,
        String sourceQuote,
        boolean quoteVerified,
        Double confidence,
        List<String> issues,
        UUID appliedEntityId,
        Instant decidedAt,
        int version) {}
