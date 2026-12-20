package ua.uateacher.common.dto;

import java.time.Instant;
import java.util.UUID;

/** Version list entry. */
public record CurriculumVersionSummaryResponse(
        UUID id,
        String editionLabel,
        String status,
        UUID sourceDocumentVersionId,
        Instant activatedAt,
        int competencyCount) {}
