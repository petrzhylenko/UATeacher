package ua.uateacher.service.impl;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.BlockedReason;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.service.GatingService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.RemediationService;
import ua.uateacher.service.TaskGatingService;
import ua.uateacher.service.TaskTransitionService;

/**
 * Consumer of {@code knowledge.mastery.changed} and {@code knowledge.gatingOverride.created}: BLOCKED → TO_DO for the
 * gated tasks whose prerequisites are now met (or overridden), and for the tasks blocked for remediation whose
 * remediated competencies are now PROFICIENT (W3; {@code consecutiveFailures} resets on the way).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaskGatingServiceImpl implements TaskGatingService {
    static final String CONSUMER = "work.gating-recheck";
    private static final Actor ACTOR = Actor.system("work");

    private final InboxService inbox;
    private final LearningTaskRepository tasks;
    private final TaskTransitionService transitions;
    private final GatingService gating;
    private final RemediationService remediation;

    @Override
    @Transactional
    public int recheck(UUID messageId, UUID studentId) {
        if (!inbox.firstTime(CONSUMER, messageId)) return 0;
        int unblocked = 0;
        for (LearningTask blocked : tasks.findBlocked(studentId, BlockedReason.PREREQUISITE_GAP)) {
            LearningTask task = tasks.findLockedById(blocked.getId()).orElseThrow();
            if (task.getStatus() != TaskStatus.BLOCKED || task.getBlockedReason() != BlockedReason.PREREQUISITE_GAP)
                continue;
            var check = gating.check(
                    studentId,
                    task.getCompetencies().stream()
                            .map(TaskCompetencyRef::getCompetencyId)
                            .toList());
            if (!check.canStart()) {
                log.debug(
                        "Task {} still gated by {} prerequisite(s)",
                        task.getId(),
                        check.unmet().size());
                continue;
            }
            transitions.transition(task, TaskStatus.TO_DO, ACTOR, TransitionReason.UNBLOCKED, null);
            unblocked++;
        }
        for (LearningTask blocked : tasks.findBlocked(studentId, BlockedReason.REMEDIATION)) {
            LearningTask task = tasks.findLockedById(blocked.getId()).orElseThrow();
            if (task.getStatus() != TaskStatus.BLOCKED || task.getBlockedReason() != BlockedReason.REMEDIATION)
                continue;
            if (!remediation.remediated(task)) {
                log.debug("Task {} still waits for remediation", task.getId());
                continue;
            }
            transitions.transition(task, TaskStatus.TO_DO, ACTOR, TransitionReason.UNBLOCKED, null);
            unblocked++;
        }
        return unblocked;
    }
}
