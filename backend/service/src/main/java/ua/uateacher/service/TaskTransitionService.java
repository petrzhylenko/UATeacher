package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.persistence.jpa.entity.LearningTask;

/**
 * The only way to change a task's status (W1): checks the authority table, freezes content on leaving BACKLOG (W6),
 * writes the history row and publishes {@code work.task.statusChanged}, all in the caller's transaction.
 */
public interface TaskTransitionService {
    /** Records the creation of a task in BACKLOG (history row {@code null → BACKLOG}). */
    void created(LearningTask task, Actor actor);

    void transition(LearningTask task, TaskStatus to, Actor actor, TransitionReason reason, UUID attemptId);
}
