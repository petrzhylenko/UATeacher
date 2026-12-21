package ua.uateacher.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.dto.BulkApproveRequest;
import ua.uateacher.common.dto.BulkApprovedResponse;
import ua.uateacher.common.dto.CompleteReviewRequest;
import ua.uateacher.common.dto.DecideRequest;
import ua.uateacher.common.dto.EditProposalRequest;
import ua.uateacher.common.dto.ProposalResponse;
import ua.uateacher.common.dto.ReviewCompletedResponse;
import ua.uateacher.service.ProposalReviewService;
import ua.uateacher.service.ReviewCompletionService;

/** Review of extraction proposals (S-04.5). */
@RestController
@RequestMapping("/api/parent")
@RequiredArgsConstructor
public class ProposalReviewController {
    static final double DEFAULT_MIN_CONFIDENCE = 0.9;
    static final int MAX_PAGE_SIZE = 500;

    private final ProposalReviewService review;
    private final ReviewCompletionService completion;

    @GetMapping("/document-versions/{id}/proposals")
    public List<ProposalResponse> proposals(
            @PathVariable UUID id,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "200") int size) {
        return review.list(id, status, page, Math.clamp(size, 1, MAX_PAGE_SIZE));
    }

    @PostMapping("/proposals/{id}/approve")
    public ProposalResponse approve(@PathVariable UUID id, @Valid @RequestBody DecideRequest body) {
        return review.approve(id, body.version());
    }

    @PostMapping("/proposals/{id}/reject")
    public ProposalResponse reject(@PathVariable UUID id, @Valid @RequestBody DecideRequest body) {
        return review.reject(id, body.version());
    }

    @PostMapping("/proposals/{id}/edit")
    public ProposalResponse edit(@PathVariable UUID id, @Valid @RequestBody EditProposalRequest body) {
        return review.edit(id, body.version(), body.payload());
    }

    @PostMapping("/document-versions/{id}/proposals/bulk-approve")
    public BulkApprovedResponse bulkApprove(@PathVariable UUID id, @Valid @RequestBody BulkApproveRequest body) {
        double min = Objects.requireNonNullElse(body.minConfidence(), DEFAULT_MIN_CONFIDENCE);
        return new BulkApprovedResponse(review.bulkApprove(id, min));
    }

    @PostMapping("/document-versions/{id}/complete-review")
    public ReviewCompletedResponse complete(
            @PathVariable UUID id, @RequestBody(required = false) CompleteReviewRequest body) {
        boolean rejectRemaining = Objects.nonNull(body) && Boolean.TRUE.equals(body.rejectRemaining());
        return completion.complete(id, rejectRemaining);
    }
}
