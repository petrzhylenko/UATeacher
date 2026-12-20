package ua.uateacher.persistence.mongo.document;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** One vision transcription of a page, with the model call that produced it (Mongo {@code ocr_results}). */
@Document("ocr_results")
public record OcrResult(
        @Id String id,
        String householdId,
        String documentVersionId,
        int schemaVersion,
        Instant createdAt,
        int page,
        String engine,
        String modelInvocationId,
        String text) {}
