package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.EvaluationError;

public interface EvaluationErrorRepository extends JpaRepository<EvaluationError, UUID> {
    @Query("select e from EvaluationError e join fetch e.code where e.evaluationId = :evaluationId")
    List<EvaluationError> findByEvaluation(UUID evaluationId);
}
