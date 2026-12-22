package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.TaskGenerationRequest;
import ua.uateacher.contract.model.TaskGenerationResponse;

/** Task generation requests (P8 first cut, D-103): a parent asks, a job generates, the task lands on the board. */
public interface TaskGenerationService {
    TaskGenerationResponse request(UUID studentId, TaskGenerationRequest request);

    /** A request made by the planner for a gap or a review (P8); validated like the parent's, not audited as theirs. */
    UUID requestForPlanner(UUID studentId, TaskGenerationRequest request, ua.uateacher.common.domain.TaskOrigin origin);

    TaskGenerationResponse get(UUID id);

    List<TaskGenerationResponse> list(UUID studentId);

    /** A remedial task for a task blocked after three failures (W3), on the given ACTIVE lesson of its subject. */
    UUID requestRemedial(ua.uateacher.persistence.jpa.entity.LearningTask blocked, UUID lessonMaterialId);

    /** A fresh variant of an Examiner task's items after a failure (W5); null when one is already being made. */
    UUID requestVariant(ua.uateacher.persistence.jpa.entity.LearningTask task);

    /** Whether a fresh variant of the task is queued or being generated. */
    boolean variantPending(UUID taskId);

    /** The {@code work.task.generate} job; idempotent per message and per request. */
    void run(UUID messageId, UUID requestId);
}
