package ua.uateacher.persistence.mongo.repository;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;
import ua.uateacher.persistence.mongo.document.OcrResult;

public interface OcrResultRepository extends MongoRepository<OcrResult, String> {
    List<OcrResult> findByDocumentVersionId(String documentVersionId);
}
