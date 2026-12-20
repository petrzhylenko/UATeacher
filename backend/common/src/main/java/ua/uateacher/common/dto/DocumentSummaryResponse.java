package ua.uateacher.common.dto;

import java.util.UUID;

/** A document with its latest version (documents list). */
public record DocumentSummaryResponse(
        UUID id,
        String docType,
        String title,
        String authors,
        String publisher,
        Integer publicationYear,
        UUID subjectId,
        Integer gradeFrom,
        Integer gradeTo,
        DocumentVersionResponse latestVersion) {}
