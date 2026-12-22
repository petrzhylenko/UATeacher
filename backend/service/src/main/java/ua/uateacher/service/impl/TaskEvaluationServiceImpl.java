package ua.uateacher.service.impl;

import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AttemptStatus;
import ua.uateacher.common.domain.EvaluationOutcome;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.TaskAttemptRepository;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.RemediationService;
import ua.uateacher.service.TaskEvaluationService;
import ua.uateacher.service.TaskGenerationService;
import ua.uateacher.service.TaskTransitionService;

/**
 * A first evaluation of the submitted attempt moves REVIEW → DONE on PASS; on FAIL it counts the consecutive failure
 * and moves to REWORK, or to BLOCKED on every third with remedial tasks requested (W3, T1); a failed Examiner task gets
 * a fresh variant of its items for the next attempt (W5). A re-evaluation
 * ({@code supersedesEvaluationId}) moves DONE ↔ REWORK (T2) unless the student has started again. Anything else is
 * stale and ignored with a warning.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaskEvaluationServiceImpl implements TaskEvaluationService {
    static final String CONSUMER = "work.evaluation-outcome";
    static final int BLOCK_EVERY = 3;
    private static final Actor ACTOR = Actor.system("evaluation-outcome");

    private final InboxService inbox;
    private final LearningTaskRepository tasks;
    private final TaskAttemptRepository attempts;
    private final TaskTransitionService transitions;
    private final RemediationService remediation;
    private final TaskGenerationService generation;

    @Override
    @Transactional
    public void onEvaluated(UUID messageId, Evaluated e) {
        if (!inbox.firstTime(CONSUMER, messageId)) return;
        LearningTask task = tasks.findLockedById(e.taskId()).orElse(null);
        TaskAttempt attempt = attempts.findById(e.attemptId()).orElse(null);
        if (Objects.isNull(task)
                || Objects.isNull(attempt)
                || !attempt.getTaskId().equals(task.getId())) {
            log.warn(
                    "Evaluation {} for unknown task {} / attempt {}: ignored",
                    e.evaluationId(),
                    e.taskId(),
                    e.attemptId());
            return;
        }
        if (Objects.nonNull(e.supersedesEvaluationId())) {
            reEvaluated(task, attempt, e);
            return;
        }
        if (task.getStatus() != TaskStatus.REVIEW || attempt.getStatus() != AttemptStatus.SUBMITTED) {
            log.warn(
                    "Evaluation {}: task {} is {} and attempt {} is {}: ignored",
                    e.evaluationId(),
                    task.getId(),
                    task.getStatus(),
                    attempt.getId(),
                    attempt.getStatus());
            return;
        }
        attempt.setStatus(AttemptStatus.EVALUATED);
        attempts.save(attempt);
        if (e.outcome() == EvaluationOutcome.PASS) {
            transitions.transition(task, TaskStatus.DONE, ACTOR, TransitionReason.EVAL_PASS, attempt.getId());
            return;
        }
        int failures = task.getConsecutiveFailures() + 1;
        task.setConsecutiveFailures(failures);
        if (failures % BLOCK_EVERY == 0) {
            remediation.onRemediationBlock(task);
            transitions.transition(
                    task, TaskStatus.BLOCKED, ACTOR, TransitionReason.REMEDIATION_BLOCK, attempt.getId());
        } else transitions.transition(task, TaskStatus.REWORK, ACTOR, TransitionReason.EVAL_FAIL, attempt.getId());
        if (task.getMode() == TaskMode.EXAMINER) generation.requestVariant(task); // W5
    }

    private void reEvaluated(LearningTask task, TaskAttempt attempt, Evaluated e) {
        if (task.getStatus() == TaskStatus.DONE && e.outcome() == EvaluationOutcome.FAIL)
            transitions.transition(task, TaskStatus.REWORK, ACTOR, TransitionReason.REEVAL_FAIL, attempt.getId());
        else if (task.getStatus() == TaskStatus.REWORK && e.outcome() == EvaluationOutcome.PASS)
            transitions.transition(task, TaskStatus.DONE, ACTOR, TransitionReason.REEVAL_PASS, attempt.getId());
        else
            log.info(
                    "Re-evaluation {} ({}) of task {} in {}: no status change",
                    e.evaluationId(),
                    e.outcome(),
                    task.getId(),
                    task.getStatus());
    }
}
