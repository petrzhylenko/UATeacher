package ua.uateacher.persistence.mongo.document;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Generation trace (ARCH-02 §15.7, D-07): the model's full output and its validation. The accepted, frozen content
 * lives in Postgres; this is never a second source of truth.
 */
@Document("generated_exercises")
@CompoundIndex(name = "household_created", def = "{'householdId': 1, 'createdAt': -1}")
@CompoundIndex(name = "accepted_ids", def = "{'acceptedAs.ids': 1}")
public record GeneratedExercise(
        @Id String id,
        String householdId,
        int schemaVersion,
        Instant createdAt,
        String purpose,
        List<String> targetCompetencyIds,
        int difficulty,
        List<String> groundingMaterialIds,
        String promptVersion,
        String modelInvocationId,
        String rawOutput,
        Validation validation,
        AcceptedAs acceptedAs) {
    public record Validation(boolean passed, List<String> problems) {}

    public record AcceptedAs(String table, List<String> ids) {}
}
