package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.common.dto.DocumentUploadRequest;
import ua.uateacher.common.dto.UploadedResponse;

/** Upload of documents and new versions, and reprocessing (S-04.1). Each new version is queued for processing. */
public interface DocumentUploadService {
    UploadedResponse upload(DocumentUploadRequest request);

    UploadedResponse uploadNewVersion(UUID documentId, byte[] bytes);

    void reprocess(UUID versionId);
}
