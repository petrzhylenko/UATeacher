package ua.uateacher.persistence.mongo.repository;

import org.springframework.data.mongodb.repository.MongoRepository;
import ua.uateacher.persistence.mongo.document.AiAnalysisResult;

public interface AiAnalysisResultRepository extends MongoRepository<AiAnalysisResult, String> {}
