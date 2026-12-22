package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.BoardStatus;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.common.domain.MaterialKind;
import ua.uateacher.common.domain.StringList;
import ua.uateacher.common.domain.TaskGenerationStatus;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskOrigin;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.TaskGenerationRequest;
import ua.uateacher.contract.model.TaskGenerationResponse;
import ua.uateacher.messaging.producer.TaskEventProducer;
import ua.uateacher.messaging.producer.TaskJobProducer;
import ua.uateacher.persistence.jpa.entity.GenerationRequest;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.RubricCriterion;
import ua.uateacher.persistence.jpa.entity.RubricVersion;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.entity.SubjectBoard;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.GenerationRequestRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.RubricVersionRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.SubjectBoardRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.GatingService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.TaskContextBuilder;
import ua.uateacher.service.TaskGenerationService;
import ua.uateacher.service.TaskGenerator;
import ua.uateacher.service.TaskGenerator.GenerationFailedException;
import ua.uateacher.service.TaskTransitionService;
import ua.uateacher.service.model.CompetencyView;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.TaskContextPack;
import ua.uateacher.service.model.TaskGenerationCommand;
import ua.uateacher.service.support.TaskItemContent;
import ua.uateacher.service.validation.TaskGenerationValidator;

/**
 * A request row is the job's durable state: QUEUED → RUNNING → SUCCEEDED | FAILED. The model calls run between two
 * short transactions. A request left RUNNING by a restart is marked FAILED ({@code INTERRUPTED}) at startup and can
 * be requested again. With no planner yet (E-15), the system schedules the new task right away: BACKLOG → TO_DO,
 * which also freezes its content (W6, D-103).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaskGenerationServiceImpl implements TaskGenerationService {
    static final String CONSUMER = "work.task-generator";
    private static final Actor ACTOR = Actor.system("task-generator");
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final int PASS_MIN_TOTAL = 71; // grade-scale default pass threshold (OQ-1)
    private static final int REMEDIAL_DIFFICULTY = 2;
    private static final Set<TaskGenerationStatus> PENDING =
            EnumSet.of(TaskGenerationStatus.QUEUED, TaskGenerationStatus.RUNNING);

    private final TaskGenerationValidator validator;
    private final GenerationRequestRepository requests;
    private final StudentRepository students;
    private final EnrollmentRepository enrollments;
    private final LearningMaterialRepository materials;
    private final RubricVersionRepository rubrics;
    private final SubjectBoardRepository boards;
    private final LearningTaskRepository tasks;
    private final TaskItemRepository items;
    private final TaskContextBuilder contexts;
    private final TaskGenerator generator;
    private final TaskTransitionService transitions;
    private final TaskJobProducer jobs;
    private final TaskEventProducer events;
    private final InboxService inbox;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final GatingService gating;

    // ------------------------------------------------------------------ parent API

    @Override
    @Transactional
    public TaskGenerationResponse request(UUID studentId, TaskGenerationRequest request) {
        TaskGenerationCommand c = validator.validate(studentId, request);
        GenerationRequest r = requests.save(GenerationRequest.builder()
                .id(Ids.next())
                .householdId(RequestContext.householdId())
                .studentId(c.studentId())
                .enrollmentId(c.enrollmentId())
                .lessonMaterialId(c.lessonMaterialId())
                .taskType(c.taskType())
                .origin(TaskOrigin.PARENT_REQUEST)
                .mode(c.mode())
                .difficulty(c.difficulty())
                .requestedBy(RequestContext.actor())
                .status(TaskGenerationStatus.QUEUED)
                .build());
        jobs.requestGeneration(r.getId());
        audit.record(AuditEntry.of(
                "TASK_GENERATION_REQUESTED",
                "TaskGenerationRequest",
                r.getId(),
                Map.of(
                        "lessonMaterialId",
                        c.lessonMaterialId().toString(),
                        "difficulty",
                        c.difficulty(),
                        "mode",
                        c.mode().name())));
        log.info(
                "Task generation {} queued for lesson {} (difficulty {})",
                r.getId(),
                c.lessonMaterialId(),
                c.difficulty());
        return response(r, lessonTitle(r.getLessonMaterialId()));
    }

    @Override
    @Transactional
    public UUID requestForPlanner(UUID studentId, TaskGenerationRequest request, TaskOrigin origin) {
        TaskGenerationCommand c = validator.validate(studentId, request);
        GenerationRequest r = requests.save(GenerationRequest.builder()
                .id(Ids.next())
                .householdId(RequestContext.householdId())
                .studentId(c.studentId())
                .enrollmentId(c.enrollmentId())
                .lessonMaterialId(c.lessonMaterialId())
                .taskType(c.taskType())
                .origin(origin)
                .mode(c.mode())
                .difficulty(c.difficulty())
                .requestedBy(RequestContext.actor())
                .status(TaskGenerationStatus.QUEUED)
                .build());
        jobs.requestGeneration(r.getId());
        log.info(
                "Task generation {} queued by the planner ({}) for lesson {}", r.getId(), origin, c.lessonMaterialId());
        return r.getId();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID requestRemedial(LearningTask blocked, UUID lessonMaterialId) {
        GenerationRequest r = requests.save(GenerationRequest.builder()
                .id(Ids.next())
                .householdId(blocked.getHouseholdId())
                .studentId(blocked.getStudentId())
                .enrollmentId(blocked.getEnrollmentId())
                .lessonMaterialId(lessonMaterialId)
                .taskType(blocked.getTaskType())
                .origin(TaskOrigin.REMEDIAL)
                .mode(TaskMode.TRAINER)
                .difficulty(REMEDIAL_DIFFICULTY)
                .remedialForTaskId(blocked.getId())
                .requestedBy(ACTOR)
                .status(TaskGenerationStatus.QUEUED)
                .build());
        jobs.requestGeneration(r.getId());
        log.info("Remedial task generation {} queued for blocked task {}", r.getId(), blocked.getId());
        return r.getId();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID requestVariant(LearningTask task) {
        if (variantPending(task.getId())) return null;
        GenerationRequest origin = requests.findFirstByTaskIdAndVariantOfTaskIdIsNullOrderByCreatedAt(task.getId())
                .orElse(null);
        if (Objects.isNull(origin)) {
            log.warn("Task {} has no generation request: no fresh variant", task.getId());
            return null;
        }
        GenerationRequest r = requests.save(GenerationRequest.builder()
                .id(Ids.next())
                .householdId(task.getHouseholdId())
                .studentId(task.getStudentId())
                .enrollmentId(task.getEnrollmentId())
                .lessonMaterialId(origin.getLessonMaterialId())
                .taskType(task.getTaskType())
                .origin(task.getOrigin())
                .mode(task.getMode())
                .difficulty(task.getDifficulty())
                .variantOfTaskId(task.getId())
                .requestedBy(ACTOR)
                .status(TaskGenerationStatus.QUEUED)
                .build());
        jobs.requestGeneration(r.getId());
        log.info("Fresh variant {} queued for task {}", r.getId(), task.getId());
        return r.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean variantPending(UUID taskId) {
        return requests.existsByVariantOfTaskIdAndStatusIn(taskId, PENDING);
    }

    @Override
    @Transactional(readOnly = true)
    public TaskGenerationResponse get(UUID id) {
        GenerationRequest r = requests.findByIdAndHouseholdId(id, RequestContext.householdId())
                .orElseThrow(() -> notFound("TaskGenerationRequest"));
        return response(r, lessonTitle(r.getLessonMaterialId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskGenerationResponse> list(UUID studentId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        return requests.findRecent(householdId, studentId).stream()
                .map(r -> response(r, r.getLessonMaterial().getTitle()))
                .toList();
    }

    // ------------------------------------------------------------------ job

    /** What the job needs between its transactions. */
    private record Prepared(
            TaskContextPack pack,
            List<String> studentNames,
            RubricVersion rubric,
            List<String> criterionCodes,
            List<String> earlierItems) {}

    @Override
    public void run(UUID messageId, UUID requestId) {
        Prepared p;
        try {
            p = tx.execute(s -> begin(messageId, requestId));
        } catch (GenerationFailedException e) {
            fail(requestId, e.code());
            return;
        }
        if (Objects.isNull(p)) return;
        TaskGenerator.Accepted accepted;
        try {
            accepted = generator.generate(p.pack(), p.studentNames(), p.earlierItems());
        } catch (GenerationFailedException e) {
            log.warn("Task generation {} failed: {} ({})", requestId, e.code(), e.getMessage());
            fail(requestId, e.code());
            return;
        }
        try {
            tx.executeWithoutResult(s -> accept(requestId, p, accepted));
        } catch (RuntimeException e) {
            log.error("Generation request {}: storing the accepted task failed", requestId, e);
            fail(requestId, "STORE_FAILED");
        }
    }

    private Prepared begin(UUID messageId, UUID requestId) {
        if (!inbox.firstTime(CONSUMER, messageId)) return null;
        GenerationRequest r = requests.findLockedById(requestId).orElse(null);
        if (Objects.isNull(r)) {
            log.warn("Generation job {} for unknown request {}: ignored", messageId, requestId);
            return null;
        }
        if (r.getStatus() != TaskGenerationStatus.QUEUED) {
            log.info("Generation job {}: request {} is {}, not QUEUED: ignored", messageId, requestId, r.getStatus());
            return null;
        }
        var enrollment = enrollments.findById(r.getEnrollmentId()).orElseThrow();
        var lesson = materials.findById(r.getLessonMaterialId()).orElseThrow();
        Student student = students.findById(r.getStudentId()).orElseThrow();
        LearningTask variantOf = Objects.isNull(r.getVariantOfTaskId())
                ? null
                : tasks.findById(r.getVariantOfTaskId()).orElseThrow();
        RubricVersion rubric = Objects.nonNull(variantOf) // W5: same rubric version
                ? rubrics.findById(variantOf.getRubricVersionId()).orElseThrow()
                : rubrics.findActive(r.getHouseholdId(), enrollment.getSubjectId(), r.getTaskType()).stream()
                        .findFirst()
                        .orElseThrow(() -> new GenerationFailedException("NO_ACTIVE_RUBRIC", "No active rubric"));
        List<String> criteria = criterionCodes(rubric);
        TaskContextPack pack = contexts.build(enrollment, lesson, r.getDifficulty());
        List<String> earlier = Objects.isNull(variantOf)
                ? List.of()
                : items.findByTaskIdOrderByVariantNoAscOrdinalAsc(variantOf.getId()).stream()
                        .map(i -> i.getPrompt().path("text").asString(""))
                        .filter(StringUtils::hasText)
                        .toList();
        r.setStatus(TaskGenerationStatus.RUNNING);
        requests.save(r);
        log.info(
                "Generation request {} RUNNING (lesson {}, {} competencies)",
                requestId,
                lesson.getId(),
                pack.competencyRefs().size());
        return new Prepared(
                pack,
                Stream.of(student.getFirstName(), student.getLastName())
                        .filter(StringUtils::hasText)
                        .toList(),
                rubric,
                criteria,
                earlier);
    }

    /** Items feed the rubric's RESULT criterion; a rubric without one gets all its criterion codes. */
    private static List<String> criterionCodes(RubricVersion rubric) {
        List<String> result = rubric.getCriteria().stream()
                .filter(c -> "RESULT".equals(c.getKind()))
                .map(RubricCriterion::getCode)
                .toList();
        return result.isEmpty()
                ? rubric.getCriteria().stream().map(RubricCriterion::getCode).toList()
                : result;
    }

    private void accept(UUID requestId, Prepared p, TaskGenerator.Accepted a) {
        GenerationRequest r = requests.findLockedById(requestId).orElseThrow();
        if (r.getStatus() != TaskGenerationStatus.RUNNING) {
            log.warn("Generation request {} is {} after generation: result dropped", requestId, r.getStatus());
            return;
        }
        if (Objects.nonNull(r.getVariantOfTaskId())) {
            acceptVariant(r, p, a);
            return;
        }
        GeneratedTaskOutput out = a.output();
        TaskContextPack pack = p.pack();
        SubjectBoard board = board(r.getHouseholdId(), r.getStudentId(), pack.subjectId());

        LearningTask task = LearningTask.builder()
                .id(Ids.next())
                .householdId(r.getHouseholdId())
                .boardId(board.getId())
                .studentId(r.getStudentId())
                .enrollmentId(r.getEnrollmentId())
                .taskType(r.getTaskType())
                .mode(r.getMode())
                .origin(r.getOrigin())
                .remedialForTaskId(r.getRemedialForTaskId())
                .titleUk(out.title().strip())
                .descriptionUk(Objects.requireNonNullElse(out.description(), "").strip())
                .instructionsUk(out.instructions().strip())
                .learningObjectives(StringList.of(out.learningObjectives()))
                .difficulty(r.getDifficulty())
                .priority(3)
                .estimatedMinutes(out.estimatedMinutes())
                .rubricVersionId(p.rubric().getId())
                .completionCriteria(JSON.createObjectNode().put("minTotal", PASS_MIN_TOTAL))
                .status(TaskStatus.BACKLOG)
                .generatedRef(a.traceId())
                .promptVersion(TaskGenerator.PROMPT + "/" + TaskGenerator.PROMPT_VERSION)
                .modelInvocationIds(a.invocationIds().toArray(UUID[]::new))
                .competencies(competencies(out, pack))
                .materialIds(new LinkedHashSet<>(pack.materialIds()))
                .build();
        tasks.insert(task);

        insertItems(task.getId(), 1, p, a);
        tasks.flush(); // items must be stored before the content freezes (W6 trigger)

        transitions.created(task, ACTOR);
        events.created(new TaskEventProducer.Created(
                task.getId(),
                Objects.requireNonNullElse(task.getVersion(), 0),
                task.getStudentId(),
                board.getId(),
                pack.subjectCode(),
                task.getTaskType().name(),
                task.getMode().name(),
                task.getOrigin().name(),
                task.getCompetencies().stream()
                        .map(TaskCompetencyRef::getCompetencyId)
                        .toList(),
                task.getDifficulty(),
                task.getEstimatedMinutes()));
        // ARCH-01 §5.3: REQUIRED prerequisites must be PROFICIENT (or overridden) before the task may start
        var gate = gating.check(
                task.getStudentId(),
                task.getCompetencies().stream()
                        .map(TaskCompetencyRef::getCompetencyId)
                        .toList());
        if (gate.canStart()) transitions.transition(task, TaskStatus.TO_DO, ACTOR, TransitionReason.SCHEDULED, null);
        else {
            transitions.transition(task, TaskStatus.BLOCKED, ACTOR, TransitionReason.GATING_BLOCK, null);
            gating.reportGaps(task.getStudentId(), gate.unmet());
        }

        r.setStatus(TaskGenerationStatus.SUCCEEDED);
        r.setTaskId(task.getId());
        r.setFinishedAt(clock.instant());
        requests.save(r);
        audit.record(
                r.getHouseholdId(),
                ACTOR,
                AuditEntry.of(
                        "TASK_GENERATED",
                        "LearningTask",
                        task.getId(),
                        Map.of(
                                "generationRequestId",
                                r.getId().toString(),
                                "items",
                                out.items().size())),
                RequestContext.correlationId());
        log.info(
                "Generation request {} SUCCEEDED: task {} with {} items",
                requestId,
                task.getId(),
                out.items().size());
    }

    private void insertItems(UUID taskId, int variantNo, Prepared p, TaskGenerator.Accepted a) {
        GeneratedTaskOutput out = a.output();
        Map<String, UUID> exercisesByLabel = exercisesByLabel(p.pack());
        for (int i = 0; i < out.items().size(); i++) {
            GeneratedTaskOutput.Item it = out.items().get(i);
            ItemType type = ItemType.valueOf(it.type());
            items.insert(TaskItem.builder()
                    .id(a.itemIds().get(i))
                    .taskId(taskId)
                    .variantNo(variantNo)
                    .ordinal(i + 1)
                    .itemType(type)
                    .prompt(TaskItemContent.prompt(it))
                    .promptSchemaVersion(TaskItemContent.PROMPT_SCHEMA_VERSION)
                    .answerKey(TaskItemContent.answerKey(it))
                    .checkMode(TaskItemContent.checkMode(type))
                    .points(BigDecimal.valueOf(it.points()))
                    .criterionCodes(p.criterionCodes().toArray(String[]::new))
                    .sourceMaterialId(exercisesByLabel.get(normLabel(it.sourceLabel())))
                    .sourceLabel(
                            StringUtils.hasText(it.sourceLabel())
                                    ? it.sourceLabel().strip()
                                    : null)
                    .build());
        }
    }

    /** W5: the fresh items become the task's next variant; the task, its competencies and rubric stay as they are. */
    private void acceptVariant(GenerationRequest r, Prepared p, TaskGenerator.Accepted a) {
        LearningTask task = tasks.findLockedById(r.getVariantOfTaskId()).orElseThrow();
        if (task.getStatus() == TaskStatus.DONE || task.getStatus() == TaskStatus.CANCELLED) {
            log.info("Variant {}: task {} is {}, items dropped", r.getId(), task.getId(), task.getStatus());
            r.setStatus(TaskGenerationStatus.FAILED);
            r.setErrorCode("TASK_CLOSED");
            r.setFinishedAt(clock.instant());
            requests.save(r);
            return;
        }
        int variantNo = items.latestVariantNo(task.getId()) + 1;
        insertItems(task.getId(), variantNo, p, a);
        items.flush();
        r.setStatus(TaskGenerationStatus.SUCCEEDED);
        r.setTaskId(task.getId());
        r.setFinishedAt(clock.instant());
        requests.save(r);
        audit.record(
                r.getHouseholdId(),
                ACTOR,
                AuditEntry.of(
                        "TASK_VARIANT_GENERATED",
                        "LearningTask",
                        task.getId(),
                        Map.of(
                                "generationRequestId",
                                r.getId().toString(),
                                "variantNo",
                                variantNo,
                                "items",
                                a.output().items().size())),
                RequestContext.correlationId());
        log.info("Variant {} SUCCEEDED: task {} variant {}", r.getId(), task.getId(), variantNo);
    }

    /** Referenced competencies; the most referenced is primary. Without refs, the pack's competencies, none primary. */
    private static Set<TaskCompetencyRef> competencies(GeneratedTaskOutput out, TaskContextPack pack) {
        Map<String, Long> counts = out.items().stream()
                .flatMap(i -> i.competencyRefs().stream())
                .filter(pack.competencyRefs()::containsKey)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        Set<TaskCompetencyRef> refs = new LinkedHashSet<>();
        if (counts.isEmpty()) {
            pack.competencyRefs().values().forEach(c -> refs.add(new TaskCompetencyRef(c.id(), false)));
            return refs;
        }
        String primary = counts.entrySet().stream()
                .max(Map.Entry.<String, Long>comparingByValue()
                        .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                .orElseThrow()
                .getKey();
        counts.keySet().stream().sorted().forEach(ref -> {
            CompetencyView c = pack.competencyRefs().get(ref);
            refs.add(new TaskCompetencyRef(c.id(), ref.equals(primary)));
        });
        return refs;
    }

    private static Map<String, UUID> exercisesByLabel(TaskContextPack pack) {
        Map<String, UUID> m = new HashMap<>();
        for (TaskContextPack.Material c : pack.children())
            if (MaterialKind.EXERCISE.name().equals(c.kind()) && StringUtils.hasText(c.label()))
                m.putIfAbsent(normLabel(c.label()), c.id());
        return m;
    }

    private static String normLabel(String label) {
        return Objects.isNull(label)
                ? ""
                : label.replaceAll("[^\\p{L}\\p{N}]", "").toLowerCase(java.util.Locale.ROOT);
    }

    private SubjectBoard board(UUID householdId, UUID studentId, UUID subjectId) {
        return boards.findByStudentIdAndSubjectId(studentId, subjectId).orElseGet(() -> {
            SubjectBoard b = boards.insert(SubjectBoard.builder()
                    .id(Ids.next())
                    .householdId(householdId)
                    .studentId(studentId)
                    .subjectId(subjectId)
                    .status(BoardStatus.ACTIVE)
                    .build());
            log.info("Board {} created for subject {}", b.getId(), subjectId);
            return b;
        });
    }

    private void fail(UUID requestId, String code) {
        tx.executeWithoutResult(s -> requests.findLockedById(requestId).ifPresent(r -> {
            if (r.getStatus() == TaskGenerationStatus.SUCCEEDED || r.getStatus() == TaskGenerationStatus.FAILED) return;
            r.setStatus(TaskGenerationStatus.FAILED);
            r.setErrorCode(code);
            r.setFinishedAt(clock.instant());
            requests.save(r);
            log.info("Generation request {} FAILED ({})", requestId, code);
        }));
    }

    /** Requests left RUNNING by a restart cannot resume: the job's message was already consumed. */
    @EventListener(ApplicationReadyEvent.class)
    public void failInterrupted() {
        Integer n = tx.execute(s -> {
            List<GenerationRequest> running = requests.findByStatus(TaskGenerationStatus.RUNNING);
            running.forEach(r -> {
                r.setStatus(TaskGenerationStatus.FAILED);
                r.setErrorCode("INTERRUPTED");
                r.setFinishedAt(clock.instant());
            });
            requests.saveAll(running);
            return running.size();
        });
        if (Objects.nonNull(n) && n > 0) log.info("{} generation request(s) interrupted by a restart marked FAILED", n);
    }

    // ------------------------------------------------------------------ mapping

    private String lessonTitle(UUID lessonId) {
        return materials.findById(lessonId).map(m -> m.getTitle()).orElse("");
    }

    private static TaskGenerationResponse response(GenerationRequest r, String lessonTitle) {
        return new TaskGenerationResponse(
                r.getId(),
                r.getStatus(),
                r.getStudentId(),
                r.getEnrollmentId(),
                r.getLessonMaterialId(),
                lessonTitle,
                r.getDifficulty(),
                r.getErrorCode(),
                r.getTaskId(),
                r.getCreatedAt(),
                r.getFinishedAt(),
                r.getMode(),
                r.getRemedialForTaskId(),
                r.getVariantOfTaskId());
    }
}
