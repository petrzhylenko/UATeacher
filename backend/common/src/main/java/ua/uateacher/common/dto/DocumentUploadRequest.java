package ua.uateacher.common.dto;

import lombok.Builder;

/** Multipart upload of a new document (ARCH-06 §6.3), assembled by the controller. */
@Builder
public record DocumentUploadRequest(
        String docType,
        String title,
        String subjectCode,
        Integer gradeFrom,
        Integer gradeTo,
        String authors,
        String publisher,
        Integer publicationYear,
        String isbn,
        String fileName,
        byte[] bytes) {}
