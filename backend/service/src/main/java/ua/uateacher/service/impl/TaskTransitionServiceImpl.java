package ua.uateacher.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.TaskStateMachine;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.common.util.Ids;
import ua.uateacher.messaging.producer.TaskEventProducer;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskStatusHistory;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.SubjectBoardRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.persistence.jpa.repository.TaskStatusHistoryRepository;
import ua.uateacher.service.TaskTransitionService;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(propagation = Propagation.MANDATORY)
public class TaskTransitionServiceImpl implements TaskTransitionService {
    private final LearningTaskRepository tasks;
    private final TaskStatusHistoryRepository history;
    private final SubjectBoardRepository boards;
    private final SubjectRepository subjects;
    private final TaskEventProducer events;
    private final Clock clock;

    @Override
    public void created(LearningTask task, Actor actor) {
        history.insert(row(task, null, TaskStatus.BACKLOG, actor, TransitionReason.CREATED, null));
        log.info("Task {} created in BACKLOG by {}", task.getId(), actor.type());
    }

    @Override
    public void transition(LearningTask task, TaskStatus to, Actor actor, TransitionReason reason, UUID attemptId) {
        TaskStatus from = task.getStatus();
        TaskStateMachine.check(from, to, actor.type(), reason);
        Instant now = clock.instant();
        task.setStatus(to);
        task.setBlockedReason(TaskStateMachine.blockedReason(to, reason));
        if (from == TaskStatus.BACKLOG && Objects.isNull(task.getContentFrozenAt())) task.setContentFrozenAt(now); // W6
        if (reason == TransitionReason.UNBLOCKED
                || reason == TransitionReason.EVAL_PASS
                || reason == TransitionReason.REEVAL_PASS) task.setConsecutiveFailures(0); // W3
        LearningTask saved = tasks.saveAndFlush(task);
        history.insert(row(saved, from, to, actor, reason, attemptId));
        events.statusChanged(
                saved.getId(),
                saved.getVersion(),
                saved.getStudentId(),
                subjectCode(saved),
                from.name(),
                to.name(),
                reason.name(),
                attemptId);
        log.info("Task {} {} → {} by {} ({})", saved.getId(), from, to, actor.type(), reason);
    }

    private String subjectCode(LearningTask t) {
        return boards.findById(t.getBoardId())
                .flatMap(b -> subjects.findById(b.getSubjectId()))
                .map(s -> s.getCode())
                .orElseThrow();
    }

    private TaskStatusHistory row(
            LearningTask t, TaskStatus from, TaskStatus to, Actor actor, TransitionReason reason, UUID attemptId) {
        return TaskStatusHistory.builder()
                .id(Ids.next())
                .taskId(t.getId())
                .fromStatus(from)
                .toStatus(to)
                .actorType(actor.type())
                .actorId(actor.id())
                .reason(reason)
                .attemptId(attemptId)
                .details(JsonMapper.shared().createObjectNode())
                .occurredAt(clock.instant())
                .build();
    }
}
