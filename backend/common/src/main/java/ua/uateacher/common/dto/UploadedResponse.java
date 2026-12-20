package ua.uateacher.common.dto;

import java.util.UUID;

/** Ids of the document and the version just created. */
public record UploadedResponse(
        UUID documentId,
        UUID documentVersionId) {}
