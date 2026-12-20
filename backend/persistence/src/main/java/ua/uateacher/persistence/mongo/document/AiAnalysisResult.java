package ua.uateacher.persistence.mongo.document;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** A raw structured model output and its validation, kept for audit and debugging (OQ-8). */
@Document("ai_analysis_results")
public record AiAnalysisResult(
        @Id String id,
        String householdId,
        int schemaVersion,
        Instant createdAt,
        String kind,
        OwnerRef ownerRef,
        String promptVersion,
        String modelInvocationId,
        String rawOutput,
        ValidationResult validationResult) {
    public record OwnerRef(String table, String id) {}

    public record ValidationResult(boolean accepted, List<String> violations) {}
}
