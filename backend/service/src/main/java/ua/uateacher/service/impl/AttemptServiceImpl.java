package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AttemptStatus;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.student.model.AttemptResponse;
import ua.uateacher.contract.student.model.AttemptSummary;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.contract.student.model.ItemResponseView;
import ua.uateacher.messaging.producer.TaskEventProducer;
import ua.uateacher.persistence.jpa.entity.AttemptItemResponse;
import ua.uateacher.persistence.jpa.entity.HintEvent;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.AttemptItemResponseRepository;
import ua.uateacher.persistence.jpa.repository.HintEventRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.TaskAttemptRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.service.AttemptService;
import ua.uateacher.service.TaskGenerationService;
import ua.uateacher.service.TaskTransitionService;
import ua.uateacher.service.mapper.WorkMapper;
import ua.uateacher.service.validation.AnswerValidator;

/**
 * Start opens a DRAFT attempt and moves the task to IN_PROGRESS (from TO_DO or REWORK); starting an IN_PROGRESS task
 * returns its open attempt, so a second tab or a retried request does no harm. Responses autosave one item at a time
 * while the attempt is a DRAFT. Submit moves the task to REVIEW and publishes {@code work.task.submitted}; unanswered
 * items count as wrong in the evaluation.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AttemptServiceImpl implements AttemptService {
    private final LearningTaskRepository tasks;
    private final TaskItemRepository items;
    private final TaskGenerationService generation;
    private final TaskAttemptRepository attempts;
    private final AttemptItemResponseRepository responses;
    private final HintEventRepository hints;
    private final TaskTransitionService transitions;
    private final TaskEventProducer events;
    private final AnswerValidator validator;
    private final WorkMapper mapper;
    private final Clock clock;

    @Override
    @Transactional
    public AttemptResponse start(UUID taskId) {
        Actor actor = RequestContext.actor();
        LearningTask task = tasks.findOwnedLocked(taskId, actor.uuid())
                .filter(t -> StudentWorkServiceImpl.VISIBLE.contains(t.getStatus()))
                .orElseThrow(() -> notFound("LearningTask"));
        if (task.getStatus() == TaskStatus.IN_PROGRESS) {
            TaskAttempt open =
                    attempts.findByTaskIdAndStatus(taskId, AttemptStatus.DRAFT).orElseThrow();
            return view(task, open);
        }
        throwIf(awaitsVariant(task, items, attempts, generation), ErrorCode.EXAM_VARIANT_PENDING);
        int variantNo = items.latestVariantNo(taskId);
        if (task.getMode() == TaskMode.EXAMINER && attempts.existsByTaskIdAndVariantNo(taskId, variantNo))
            log.warn("Examiner task {}: no fresh variant could be made, variant {} is used again", taskId, variantNo);
        TaskAttempt attempt = attempts.save(TaskAttempt.builder()
                .id(Ids.next())
                .taskId(taskId)
                .attemptNo(attempts.maxAttemptNo(taskId) + 1)
                .variantNo(variantNo) // W5: the newest variant
                .status(AttemptStatus.DRAFT)
                .startedAt(clock.instant())
                .build());
        transitions.transition(task, TaskStatus.IN_PROGRESS, actor, TransitionReason.STARTED, attempt.getId());
        log.info("Task {}: attempt {} (#{}) started", taskId, attempt.getId(), attempt.getAttemptNo());
        return view(task, attempt);
    }

    /**
     * W5: an Examiner task whose newest variant was already attempted waits while a fresh one is being generated. When
     * generation failed there is nothing to wait for, and the newest variant is used again.
     */
    static boolean awaitsVariant(
            LearningTask task,
            TaskItemRepository items,
            TaskAttemptRepository attempts,
            TaskGenerationService generation) {
        if (task.getMode() != TaskMode.EXAMINER) return false;
        int latest = items.latestVariantNo(task.getId());
        return attempts.existsByTaskIdAndVariantNo(task.getId(), latest) && generation.variantPending(task.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AttemptSummary> list(UUID taskId) {
        tasks.findByIdAndStudentId(taskId, RequestContext.actor().uuid())
                .filter(t -> StudentWorkServiceImpl.VISIBLE.contains(t.getStatus()))
                .orElseThrow(() -> notFound("LearningTask"));
        return attempts.findByTaskIdOrderByAttemptNo(taskId).stream()
                .map(mapper::attemptSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AttemptResponse get(UUID attemptId) {
        TaskAttempt a =
                attempts.findOwned(attemptId, RequestContext.actor().uuid()).orElseThrow(() -> notFound("TaskAttempt"));
        return view(a.getTask(), a);
    }

    @Override
    @Transactional
    public ItemResponseView save(UUID attemptId, UUID itemId, ItemAnswer answer) {
        TaskAttempt a = attempts.findOwnedLocked(
                        attemptId, RequestContext.actor().uuid())
                .orElseThrow(() -> notFound("TaskAttempt"));
        throwIf(a.getStatus() != AttemptStatus.DRAFT, ErrorCode.INVALID_STATE, "Attempt", a.getStatus());
        TaskItem item = items.findById(itemId)
                .filter(i -> i.getTaskId().equals(a.getTaskId()) && i.getVariantNo() == a.getVariantNo())
                .orElseThrow(() -> notFound("TaskItem"));
        JsonNode normalized = validator.normalize(item, answer);
        var key = new AttemptItemResponse.Key(attemptId, itemId);
        if (Objects.isNull(normalized)) {
            responses.findById(key).ifPresent(responses::delete);
            log.debug("Attempt {}: response to item {} cleared", attemptId, itemId);
            return new ItemResponseView(itemId, mapper.studentAnswer(null), null);
        }
        AttemptItemResponse r = responses
                .findById(key)
                .orElseGet(() -> AttemptItemResponse.builder()
                        .attemptId(attemptId)
                        .taskItemId(itemId)
                        .build());
        r.setResponse(normalized);
        r.setAnsweredAt(clock.instant());
        responses.save(r);
        log.debug("Attempt {}: response to item {} saved", attemptId, itemId);
        return mapper.responseView(r);
    }

    @Override
    @Transactional
    public AttemptSummary submit(UUID attemptId) {
        Actor actor = RequestContext.actor();
        TaskAttempt a = attempts.findOwnedLocked(attemptId, actor.uuid()).orElseThrow(() -> notFound("TaskAttempt"));
        throwIf(a.getStatus() != AttemptStatus.DRAFT, ErrorCode.INVALID_STATE, "Attempt", a.getStatus());
        LearningTask task = tasks.findLockedById(a.getTaskId()).orElseThrow();
        // A5: an Examiner attempt with any hint is invalid (the DB trigger already refuses such hints)
        throwIf(task.getMode() == TaskMode.EXAMINER && hints.existsByAttemptId(attemptId), ErrorCode.HINTS_NOT_ALLOWED);
        a.setStatus(AttemptStatus.SUBMITTED);
        a.setSubmittedAt(clock.instant());
        attempts.save(a);
        transitions.transition(task, TaskStatus.REVIEW, actor, TransitionReason.SUBMITTED, a.getId());
        events.submitted(
                task.getId(),
                task.getVersion(),
                a.getId(),
                a.getAttemptNo(),
                task.getStudentId(),
                task.getMode().name(),
                task.getTaskType().name());
        int answered = responses.findByAttemptId(attemptId).size();
        log.info("Task {}: attempt {} submitted ({} answered)", task.getId(), attemptId, answered);
        return mapper.attemptSummary(a);
    }

    private AttemptResponse view(LearningTask task, TaskAttempt a) {
        List<HintEvent> given = hints.findByAttemptIdOrderByRequestedAt(a.getId());
        List<TaskItem> taskItems = items.findByTaskIdAndVariantNoOrderByOrdinal(task.getId(), a.getVariantNo());
        Map<UUID, AttemptItemResponse> saved = responses.findByAttemptId(a.getId()).stream()
                .collect(Collectors.toMap(AttemptItemResponse::getTaskItemId, Function.identity()));
        return new AttemptResponse(
                mapper.attemptSummary(a),
                task.getTitleUk(),
                task.getInstructionsUk(),
                mapper.studentItems(taskItems),
                taskItems.stream()
                        .map(i -> saved.get(i.getId()))
                        .filter(Objects::nonNull)
                        .map(mapper::responseView)
                        .toList(),
                given.stream().map(mapper::hintView).toList(),
                a.getStatus() == AttemptStatus.DRAFT
                        && task.getMode() == TaskMode.TRAINER
                        && given.size() < HintServiceImpl.MAX_PER_ATTEMPT);
    }
}
