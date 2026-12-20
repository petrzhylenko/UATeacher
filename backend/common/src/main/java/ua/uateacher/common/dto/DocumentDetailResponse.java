package ua.uateacher.common.dto;

import java.util.List;
import java.util.UUID;

/** A document with all its versions, newest first. */
public record DocumentDetailResponse(
        UUID id,
        String docType,
        String title,
        String authors,
        String publisher,
        Integer publicationYear,
        UUID subjectId,
        Integer gradeFrom,
        Integer gradeTo,
        List<DocumentVersionResponse> versions) {}
