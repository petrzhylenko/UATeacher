package ua.uateacher.service;

import java.util.UUID;

/**
 * Starts document processing for a {@code content.document.process} job: marks the version PROCESSING and hands
 * it to a worker (D-86). Versions left PROCESSING by a restart are resumed at startup.
 */
public interface DocumentProcessingService {
    String CONSUMER = "content.document-process";

    /** Handles a processing job once per message id; runs in the job's request context. */
    void start(UUID messageId, UUID versionId);
}
