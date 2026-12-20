package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.dto.ProposalResponse;

/** Parent decisions on extraction proposals (S-04.5, CT1). Each decision checks the proposal's version. */
public interface ProposalReviewService {
    List<ProposalResponse> list(UUID versionId, String status, int page, int size);

    ProposalResponse approve(UUID proposalId, int expectedVersion);

    ProposalResponse reject(UUID proposalId, int expectedVersion);

    ProposalResponse edit(UUID proposalId, int expectedVersion, JsonNode payload);

    /** Approves the clean, verified proposals with at least this confidence (D-88); returns how many. */
    int bulkApprove(UUID versionId, double minConfidence);
}
