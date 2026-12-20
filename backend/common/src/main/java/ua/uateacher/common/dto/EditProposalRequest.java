package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

/** The parent corrects a proposal; the edit is what gets applied. */
public record EditProposalRequest(
        @NotNull Integer version,
        @NotNull JsonNode payload) {}
