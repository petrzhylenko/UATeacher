package ua.uateacher.persistence.mongo.document;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** All page texts of one document version (Mongo {@code parsed_documents}, ARCH-02 §17). */
@Document("parsed_documents")
public record ParsedDocument(
        @Id String id,
        String householdId,
        String documentVersionId,
        int schemaVersion,
        Instant createdAt,
        int pageCount,
        List<Page> pages) {
    public record Page(int page, String text, String source, String imageMediaId) {}
}
