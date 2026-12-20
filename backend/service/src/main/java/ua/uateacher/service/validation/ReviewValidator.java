package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.stale;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.service.model.DocumentVersionView;

/** State checks of the review flow (S-04.5). */
@Component
public class ReviewValidator {
    /** Decisions are allowed only while the version is EXTRACTED or IN_REVIEW. */
    public DocumentVersionView requireReviewable(DocumentVersionView v) {
        throwIf(!v.status().reviewable(), ErrorCode.INVALID_STATE, "Document version", v.status());
        return v;
    }

    /** A decision needs the version the parent saw, and the proposal must not be applied yet. */
    public void requireDecidable(Proposal p, int expectedVersion) {
        throwIf(p.getStatus() == ProposalStatus.APPLIED, ErrorCode.ALREADY_APPLIED, p.getId());
        if (p.getVersion() != expectedVersion) throw stale();
    }

    /** Completion needs every proposal decided, unless the parent rejects the rest. */
    public void requireAllDecided(long pending, boolean rejectRemaining) {
        throwIf(pending > 0 && !rejectRemaining, ErrorCode.PENDING_PROPOSALS, pending);
    }
}
