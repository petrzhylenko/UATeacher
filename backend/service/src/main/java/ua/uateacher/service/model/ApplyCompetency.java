package ua.uateacher.service.model;

import java.util.List;
import java.util.UUID;
import lombok.Builder;

/** Adds one competency (and missing nodes of its path) to a DRAFT version, from an approved proposal (CT1). */
@Builder
public record ApplyCompetency(
        UUID curriculumSubjectId,
        List<String> nodePath,
        String code,
        String statement,
        int grade,
        UUID sourceDocumentVersionId,
        int sourcePage,
        String sourceQuote,
        UUID proposalId) {}
