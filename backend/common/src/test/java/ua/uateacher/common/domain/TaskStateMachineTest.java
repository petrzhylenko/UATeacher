package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Random;
import org.junit.jupiter.api.Test;
import ua.uateacher.common.exception.DomainException;
import ua.uateacher.common.exception.ErrorCode;

/** ARCH-01 §7.2 transition authority table and invariants W1–W3 (D-03). */
class TaskStateMachineTest {
    @Test
    void theStudentNeverCausesDone() { // W2
        for (TaskStatus from : TaskStatus.values())
            assertThat(TaskStateMachine.allowed(from, TaskStatus.DONE, ActorType.STUDENT))
                    .isFalse();
    }

    @Test
    void parentsAndAiAgentsNeverChangeStatusDirectly() {
        for (TaskStateMachine.Rule r : TaskStateMachine.rules())
            assertThat(r.actor()).isIn(ActorType.STUDENT, ActorType.SYSTEM);
        for (ActorType actor : new ActorType[] {ActorType.PARENT, ActorType.AI_AGENT, ActorType.ADMIN})
            for (TaskStatus from : TaskStatus.values())
                for (TaskStatus to : TaskStatus.values())
                    assertThat(TaskStateMachine.allowed(from, to, actor)).isFalse();
    }

    @Test
    void studentStartsAndSubmitsTheSystemSchedulesAndEvaluates() {
        TaskStateMachine.check(TaskStatus.BACKLOG, TaskStatus.TO_DO, ActorType.SYSTEM, TransitionReason.SCHEDULED);
        TaskStateMachine.check(TaskStatus.TO_DO, TaskStatus.IN_PROGRESS, ActorType.STUDENT, TransitionReason.STARTED);
        TaskStateMachine.check(
                TaskStatus.IN_PROGRESS, TaskStatus.REVIEW, ActorType.STUDENT, TransitionReason.SUBMITTED);
        TaskStateMachine.check(TaskStatus.REVIEW, TaskStatus.REWORK, ActorType.SYSTEM, TransitionReason.EVAL_FAIL);
        TaskStateMachine.check(TaskStatus.REWORK, TaskStatus.IN_PROGRESS, ActorType.STUDENT, TransitionReason.STARTED);
        TaskStateMachine.check(TaskStatus.REVIEW, TaskStatus.DONE, ActorType.SYSTEM, TransitionReason.EVAL_PASS);
    }

    @Test
    void wrongActorIsForbiddenAndUnknownEdgeOrReasonIsAConflict() {
        assertThatThrownBy(() -> TaskStateMachine.check(
                        TaskStatus.TO_DO, TaskStatus.IN_PROGRESS, ActorType.SYSTEM, TransitionReason.STARTED))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.TRANSITION_FORBIDDEN));
        assertThatThrownBy(() -> TaskStateMachine.check(
                        TaskStatus.TO_DO, TaskStatus.DONE, ActorType.SYSTEM, TransitionReason.EVAL_PASS))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.TRANSITION_NOT_ALLOWED));
        assertThatThrownBy(() -> TaskStateMachine.check(
                        TaskStatus.REVIEW, TaskStatus.DONE, ActorType.SYSTEM, TransitionReason.SCHEDULED))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.TRANSITION_NOT_ALLOWED));
    }

    @Test
    void blockedAlwaysHasAReasonAndTerminalStatesHaveNoWayOutButReEvaluation() {
        assertThat(TaskStateMachine.blockedReason(TaskStatus.BLOCKED, TransitionReason.REMEDIATION_BLOCK))
                .isEqualTo(BlockedReason.REMEDIATION);
        assertThat(TaskStateMachine.blockedReason(TaskStatus.BLOCKED, TransitionReason.GATING_BLOCK))
                .isEqualTo(BlockedReason.PREREQUISITE_GAP);
        assertThat(TaskStateMachine.blockedReason(TaskStatus.TO_DO, TransitionReason.UNBLOCKED))
                .isNull();
        assertThat(TaskStateMachine.rules().stream().filter(r -> r.from() == TaskStatus.CANCELLED))
                .isEmpty();
        assertThat(TaskStateMachine.rules().stream().filter(r -> r.from() == TaskStatus.DONE))
                .allSatisfy(r -> assertThat(r.reasons()).containsExactly(TransitionReason.REEVAL_FAIL));
    }

    /** Random walks through allowed rules never reach DONE by a student step (D-03 property check). */
    @Test
    void randomWalksKeepTheInvariants() {
        Random random = new Random(42);
        for (int walk = 0; walk < 500; walk++) {
            TaskStatus s = TaskStatus.BACKLOG;
            for (int step = 0; step < 30; step++) {
                TaskStatus from = s;
                var options = TaskStateMachine.rules().stream()
                        .filter(r -> r.from() == from)
                        .toList();
                if (options.isEmpty()) {
                    assertThat(TaskStateMachine.terminal(s)).isTrue();
                    break;
                }
                var r = options.get(random.nextInt(options.size()));
                var reason = r.reasons().iterator().next();
                TaskStateMachine.check(r.from(), r.to(), r.actor(), reason);
                if (r.to() == TaskStatus.DONE) assertThat(r.actor()).isEqualTo(ActorType.SYSTEM);
                s = r.to();
            }
        }
    }
}
