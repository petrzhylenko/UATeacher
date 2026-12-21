package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.contract.model.ReviewCompletedResponse;

/**
 * Completes a version's review: applies the accepted proposals in one transaction and makes the version ACTIVE;
 * the previous ACTIVE version of the document is superseded and its materials retired.
 */
public interface ReviewCompletionService {
    ReviewCompletedResponse complete(UUID versionId, boolean rejectRemaining);
}
