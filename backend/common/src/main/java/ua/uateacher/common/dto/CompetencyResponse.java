package ua.uateacher.common.dto;

import java.util.UUID;

/** An expected learning outcome with its source in the program document. */
public record CompetencyResponse(
        UUID id,
        String code,
        String statement,
        int grade,
        String status,
        UUID sourceDocumentVersionId,
        int sourcePage,
        String sourceQuote,
        UUID createdFromProposalId) {}
