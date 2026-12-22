package ua.uateacher.persistence.mongo.repository;

import org.springframework.data.mongodb.repository.MongoRepository;
import ua.uateacher.persistence.mongo.document.GeneratedExercise;

public interface GeneratedExerciseRepository extends MongoRepository<GeneratedExercise, String> {}
