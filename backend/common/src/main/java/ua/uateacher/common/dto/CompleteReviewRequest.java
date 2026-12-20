package ua.uateacher.common.dto;

/** Completes the review; optionally rejects what is still pending. */
public record CompleteReviewRequest(
        Boolean rejectRemaining) {}
