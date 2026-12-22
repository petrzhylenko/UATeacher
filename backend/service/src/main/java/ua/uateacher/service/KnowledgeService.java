package ua.uateacher.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.CompetencyMasteryResponse;
import ua.uateacher.contract.model.KnowledgeMapResponse;

/**
 * Knowledge (E-06): append-only evidence from evaluations, the mastery projection computed by {@code
 * MasteryCalculator}, and the knowledge map. Nothing sets mastery directly (K3).
 */
public interface KnowledgeService {

    record EvidenceInput(
            UUID competencyId,
            BigDecimal score,
            int difficulty,
            BigDecimal independence,
            String exerciseType,
            Boolean demonstratesUnderstanding) {}

    /** An {@code assessment.evaluation.completed} event. */
    record EvaluationCompleted(
            UUID messageId,
            UUID evaluationId,
            UUID studentId,
            String purpose,
            UUID supersedesEvaluationId,
            Instant observedAt,
            int inputsVersion,
            List<EvidenceInput> inputs) {}

    /** Appends the evidence (once per message), revokes the superseded evaluation's evidence, updates the projection. */
    void onEvaluationCompleted(EvaluationCompleted event);

    /** Recomputes every projection row of one student, or of everyone when {@code studentId} is null (K4). */
    int rebuild(UUID studentId);

    /** Recomputes proficient and mastered competencies at the current time; flags the ones fading (S-06.4). */
    int decay();

    KnowledgeMapResponse parentMap(UUID studentId, UUID subjectId);

    CompetencyMasteryResponse parentCompetency(UUID studentId, UUID competencyId);

    ua.uateacher.contract.student.model.KnowledgeMapResponse studentMap(UUID subjectId);

    ua.uateacher.contract.student.model.CompetencyMasteryResponse studentCompetency(UUID competencyId);
}
