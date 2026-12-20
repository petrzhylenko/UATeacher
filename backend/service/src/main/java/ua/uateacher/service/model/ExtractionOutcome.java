package ua.uateacher.service.model;

/** Stage 2 output: proposals created, chunks sent and chunks whose output stayed invalid. */
public record ExtractionOutcome(int proposals, int chunks, int failedChunks) {
    public static final ExtractionOutcome NONE = new ExtractionOutcome(0, 0, 0);
}
