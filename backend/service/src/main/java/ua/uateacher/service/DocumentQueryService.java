package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.DocumentDetailResponse;
import ua.uateacher.contract.model.DocumentSummaryResponse;
import ua.uateacher.contract.model.VersionStatusResponse;
import ua.uateacher.service.model.DocumentVersionView;

/** The household's document registry (S-04.1). */
public interface DocumentQueryService {
    List<DocumentSummaryResponse> documents();

    DocumentDetailResponse document(UUID documentId);

    /** Processing status, proposal counts and extraction runs of a version. */
    VersionStatusResponse versionStatus(UUID versionId);

    /** The version with its document, if it belongs to the current household; 404 otherwise. */
    DocumentVersionView view(UUID versionId);
}
