package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.EvaluationCriterionScore;

public interface EvaluationCriterionScoreRepository
        extends JpaRepository<EvaluationCriterionScore, EvaluationCriterionScore.Key> {
    @Query("select s from EvaluationCriterionScore s join fetch s.criterion c where s.evaluationId = :evaluationId"
            + " order by c.ordinal")
    List<EvaluationCriterionScore> findByEvaluation(UUID evaluationId);
}
