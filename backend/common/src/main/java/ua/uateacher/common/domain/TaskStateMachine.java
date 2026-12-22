package ua.uateacher.common.domain;

import static ua.uateacher.common.domain.ActorType.STUDENT;
import static ua.uateacher.common.domain.ActorType.SYSTEM;
import static ua.uateacher.common.domain.TaskStatus.BACKLOG;
import static ua.uateacher.common.domain.TaskStatus.BLOCKED;
import static ua.uateacher.common.domain.TaskStatus.CANCELLED;
import static ua.uateacher.common.domain.TaskStatus.DONE;
import static ua.uateacher.common.domain.TaskStatus.IN_PROGRESS;
import static ua.uateacher.common.domain.TaskStatus.REVIEW;
import static ua.uateacher.common.domain.TaskStatus.REWORK;
import static ua.uateacher.common.domain.TaskStatus.TO_DO;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.ExceptionUtils;

/**
 * The task state machine and its actor authority table (ARCH-01 §7.2, D-03). Pure: callers apply the result and
 * write the history row in the same transaction (W1). The student can never cause {@code → DONE} (W2); parents and
 * AI agents change status only indirectly, through the system.
 */
@UtilityClass
public class TaskStateMachine {
    /** One allowed edge: who may take it and with which reasons. */
    public record Rule(TaskStatus from, TaskStatus to, ActorType actor, Set<TransitionReason> reasons) {}

    private static final List<Rule> RULES = List.of(
            rule(BACKLOG, TO_DO, SYSTEM, TransitionReason.SCHEDULED, TransitionReason.UNBLOCKED),
            rule(BACKLOG, BLOCKED, SYSTEM, TransitionReason.GATING_BLOCK),
            rule(TO_DO, IN_PROGRESS, STUDENT, TransitionReason.STARTED),
            rule(TO_DO, BLOCKED, SYSTEM, TransitionReason.GATING_BLOCK),
            rule(IN_PROGRESS, REVIEW, STUDENT, TransitionReason.SUBMITTED),
            rule(REVIEW, DONE, SYSTEM, TransitionReason.EVAL_PASS),
            rule(REVIEW, REWORK, SYSTEM, TransitionReason.EVAL_FAIL),
            rule(REVIEW, BLOCKED, SYSTEM, TransitionReason.REMEDIATION_BLOCK),
            rule(REWORK, IN_PROGRESS, STUDENT, TransitionReason.STARTED),
            rule(BLOCKED, TO_DO, SYSTEM, TransitionReason.UNBLOCKED),
            rule(DONE, REWORK, SYSTEM, TransitionReason.REEVAL_FAIL),
            rule(REWORK, DONE, SYSTEM, TransitionReason.REEVAL_PASS),
            rule(BACKLOG, CANCELLED, SYSTEM, TransitionReason.REPLAN_CANCEL),
            rule(TO_DO, CANCELLED, SYSTEM, TransitionReason.REPLAN_CANCEL),
            rule(BLOCKED, CANCELLED, SYSTEM, TransitionReason.REPLAN_CANCEL));

    private static final Set<TaskStatus> TERMINAL = EnumSet.of(DONE, CANCELLED);

    /**
     * Checks a transition. Unknown edge or reason: {@code TRANSITION_NOT_ALLOWED} (409); known edge but the wrong
     * actor: {@code TRANSITION_FORBIDDEN} (403).
     */
    public Rule check(TaskStatus from, TaskStatus to, ActorType actor, TransitionReason reason) {
        Objects.requireNonNull(actor, "actor");
        Rule rule =
                find(from, to).orElseThrow(() -> ExceptionUtils.exception(ErrorCode.TRANSITION_NOT_ALLOWED, from, to));
        ExceptionUtils.throwIf(rule.actor() != actor, ErrorCode.TRANSITION_FORBIDDEN, actor, from, to);
        ExceptionUtils.throwIf(!rule.reasons().contains(reason), ErrorCode.TRANSITION_NOT_ALLOWED, from, to);
        return rule;
    }

    public boolean allowed(TaskStatus from, TaskStatus to, ActorType actor) {
        return find(from, to).map(r -> r.actor() == actor).orElse(false);
    }

    /** The reason a task is BLOCKED after this transition, or null when it is not BLOCKED (DB check). */
    public BlockedReason blockedReason(TaskStatus to, TransitionReason reason) {
        if (to != BLOCKED) return null;
        return reason == TransitionReason.REMEDIATION_BLOCK
                ? BlockedReason.REMEDIATION
                : BlockedReason.PREREQUISITE_GAP;
    }

    public boolean terminal(TaskStatus status) {
        return TERMINAL.contains(status);
    }

    public List<Rule> rules() {
        return RULES;
    }

    private Optional<Rule> find(TaskStatus from, TaskStatus to) {
        return RULES.stream().filter(r -> r.from() == from && r.to() == to).findFirst();
    }

    private Rule rule(TaskStatus from, TaskStatus to, ActorType actor, TransitionReason... reasons) {
        return new Rule(from, to, actor, Set.of(reasons));
    }
}
