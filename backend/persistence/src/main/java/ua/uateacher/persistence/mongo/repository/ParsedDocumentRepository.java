package ua.uateacher.persistence.mongo.repository;

import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import ua.uateacher.persistence.mongo.document.ParsedDocument;

public interface ParsedDocumentRepository extends MongoRepository<ParsedDocument, String> {
    Optional<ParsedDocument> findFirstByDocumentVersionIdAndHouseholdId(String documentVersionId, String householdId);

    long deleteByDocumentVersionId(String documentVersionId);
}
