package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.common.domain.EvaluationOutcome;

/** Moves a task by an evaluation result (T-08.4.3, W3, T2); consumer of {@code assessment.evaluation.completed}. */
public interface TaskEvaluationService {
    record Evaluated(
            UUID evaluationId, UUID taskId, UUID attemptId, EvaluationOutcome outcome, UUID supersedesEvaluationId) {}

    void onEvaluated(UUID messageId, Evaluated e);
}
