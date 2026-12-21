package ua.uateacher.api.controller;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.contract.api.ReviewApi;
import ua.uateacher.contract.model.BulkApproveRequest;
import ua.uateacher.contract.model.BulkApprovedResponse;
import ua.uateacher.contract.model.CompleteReviewRequest;
import ua.uateacher.contract.model.DecideRequest;
import ua.uateacher.contract.model.EditProposalRequest;
import ua.uateacher.contract.model.ProposalResponse;
import ua.uateacher.contract.model.ReviewCompletedResponse;
import ua.uateacher.service.ProposalReviewService;
import ua.uateacher.service.ReviewCompletionService;

/** Review of extraction proposals (S-04.5). */
@RestController
@RequiredArgsConstructor
public class ProposalReviewController implements ReviewApi {
    private final ProposalReviewService review;
    private final ReviewCompletionService completion;

    @Override
    public List<ProposalResponse> listProposals(UUID id, ProposalStatus status, Integer page, Integer size) {
        return review.list(id, status, page, size);
    }

    @Override
    public ProposalResponse approveProposal(UUID id, DecideRequest body) {
        return review.approve(id, body.version());
    }

    @Override
    public ProposalResponse rejectProposal(UUID id, DecideRequest body) {
        return review.reject(id, body.version());
    }

    @Override
    public ProposalResponse editProposal(UUID id, EditProposalRequest body) {
        return review.edit(id, body.version(), body.payload());
    }

    @Override
    public BulkApprovedResponse bulkApproveProposals(UUID id, BulkApproveRequest body) {
        return new BulkApprovedResponse(review.bulkApprove(id, body.minConfidence()));
    }

    @Override
    public ReviewCompletedResponse completeReview(UUID id, CompleteReviewRequest body) {
        return completion.complete(id, Objects.nonNull(body) && Boolean.TRUE.equals(body.rejectRemaining()));
    }
}
