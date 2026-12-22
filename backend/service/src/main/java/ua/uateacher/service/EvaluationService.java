package ua.uateacher.service;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import ua.uateacher.contract.model.ParentEvaluationResponse;
import ua.uateacher.contract.student.model.StudentEvaluationResponse;

/** Grading of submitted attempts (E-07 first cut, D-105). */
public interface EvaluationService {
    /** Consumer of {@code work.task.submitted}: the full pipeline, asynchronously (T-07.4.3). */
    void onSubmitted(UUID messageId, UUID attemptId);

    /** Consumer of {@code assessment.evaluation.run}: the parent asked to check the attempt again. */
    void onRunRequested(UUID messageId, UUID attemptId);

    /** The parent asks to check an attempt again after a failed or inconclusive evaluation (202). */
    void retry(UUID attemptId);

    /** The signed-in student's result of an attempt; PENDING while it is checked. */
    StudentEvaluationResponse forStudent(UUID attemptId);

    /** The parent's view of the evaluation to show for each attempt (effective, else latest). */
    Map<UUID, ParentEvaluationResponse> forParent(Collection<UUID> attemptIds);
}
