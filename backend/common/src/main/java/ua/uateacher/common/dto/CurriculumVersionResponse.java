package ua.uateacher.common.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/** A curriculum version with its subject trees and dependencies. */
@Builder
public record CurriculumVersionResponse(
        UUID id,
        UUID curriculumId,
        String curriculumName,
        String editionLabel,
        String status,
        UUID sourceDocumentVersionId,
        Instant activatedAt,
        int version,
        List<CurriculumSubjectTreeResponse> subjects,
        List<CompetencyDependencyResponse> dependencies) {}
