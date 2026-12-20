package ua.uateacher.common.dto;

import java.time.Instant;
import java.util.UUID;

/** One uploaded file version and its processing state. */
public record DocumentVersionResponse(
        UUID id,
        UUID documentId,
        int versionNo,
        String status,
        String statusReason,
        Integer pageCount,
        Boolean hasTextLayer,
        Boolean ocrRequired,
        Instant createdAt,
        Instant updatedAt,
        int version) {}
