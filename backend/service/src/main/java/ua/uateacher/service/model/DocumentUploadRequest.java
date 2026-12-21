package ua.uateacher.service.model;

import lombok.Builder;
import ua.uateacher.common.domain.DocType;

/** Multipart upload of a new document (ARCH-06 §6.3), assembled by the controller. */
@Builder
public record DocumentUploadRequest(
        DocType docType,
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
