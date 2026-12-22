package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AttemptStatus;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.DeterministicGrader;
import ua.uateacher.common.domain.ErrorSeverity;
import ua.uateacher.common.domain.EvaluationKind;
import ua.uateacher.common.domain.EvaluationOutcome;
import ua.uateacher.common.domain.EvaluationStatus;
import ua.uateacher.common.domain.NextAction;
import ua.uateacher.common.domain.Scoring;
import ua.uateacher.common.domain.ScoringMode;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.ParentEvaluationResponse;
import ua.uateacher.contract.student.model.StudentEvaluationResponse;
import ua.uateacher.messaging.producer.EvaluationEventProducer;
import ua.uateacher.persistence.jpa.entity.AttemptItemResponse;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.Evaluation;
import ua.uateacher.persistence.jpa.entity.EvaluationCriterionScore;
import ua.uateacher.persistence.jpa.entity.EvaluationError;
import ua.uateacher.persistence.jpa.entity.GradeScaleVersion;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.RubricVersion;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.AttemptItemResponseRepository;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.ErrorCodeRepository;
import ua.uateacher.persistence.jpa.repository.EvaluationCriterionScoreRepository;
import ua.uateacher.persistence.jpa.repository.EvaluationErrorRepository;
import ua.uateacher.persistence.jpa.repository.EvaluationRepository;
import ua.uateacher.persistence.jpa.repository.GradeScaleVersionRepository;
import ua.uateacher.persistence.jpa.repository.HintEventRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.RubricVersionRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.TaskAttemptRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.service.AnswerEvaluator;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.EvaluationService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.mapper.EvaluationMapper;
import ua.uateacher.service.model.EvaluationProposal;
import ua.uateacher.service.model.GradingInput;
import ua.uateacher.service.support.Independence;

/**
 * "LLM proposes, domain decides" (ARCH-01 §6.2) in three steps: a short transaction stores a PENDING evaluation and
 * reads what grading needs; key-checked items are scored by code and AI-checked answers by {@link AnswerEvaluator},
 * outside any transaction; a second transaction stores the result and publishes {@code assessment.evaluation.completed}
 * (work moves the task) or {@code assessment.evaluation.inconclusive}. Totals, grade and outcome are computed by code
 * (A1). Unanswered items score 0, and an unanswered open question is not sent to the model. An evaluation left
 * PENDING by a restart is marked FAILED_TECHNICAL ({@code INTERRUPTED}); the parent can ask for another check.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EvaluationServiceImpl implements EvaluationService {
    static final String SUBMITTED_CONSUMER = "assessment.task-submitted";
    static final String RUN_CONSUMER = "assessment.evaluation-run";
    static final String GRADE_SCALE = "UA_12";
    private static final JsonMapper JSON = JsonMapper.shared();

    private final InboxService inbox;
    private final TaskAttemptRepository attempts;
    private final LearningTaskRepository tasks;
    private final TaskItemRepository items;
    private final HintEventRepository hints;
    private final AttemptItemResponseRepository responses;
    private final RubricVersionRepository rubrics;
    private final GradeScaleVersionRepository scales;
    private final ErrorCodeRepository errorCodes;
    private final EnrollmentRepository enrollments;
    private final StudentRepository students;
    private final EvaluationRepository evaluations;
    private final EvaluationCriterionScoreRepository scores;
    private final EvaluationErrorRepository errors;
    private final AnswerEvaluator evaluator;
    private final EvaluationEventProducer events;
    private final AuditService audit;
    private final EvaluationMapper mapper;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Override
    public void onSubmitted(UUID messageId, UUID attemptId) {
        run(messageId, SUBMITTED_CONSUMER, attemptId);
    }

    @Override
    public void onRunRequested(UUID messageId, UUID attemptId) {
        run(messageId, RUN_CONSUMER, attemptId);
    }

    private void run(UUID messageId, String consumer, UUID attemptId) {
        GradingInput in = tx.execute(s -> begin(messageId, consumer, attemptId));
        if (Objects.isNull(in)) return;
        Graded graded;
        try {
            graded = grade(in);
        } catch (AnswerEvaluator.EvaluationFailedException e) {
            log.warn("Evaluation {} failed: {} ({})", in.evaluationId(), e.getCode(), e.getMessage());
            fail(in.evaluationId(), e.getCode(), e.getInvocationIds());
            return;
        } catch (RuntimeException e) {
            log.error("Evaluation {} failed", in.evaluationId(), e);
            fail(in.evaluationId(), "ERROR", List.of());
            return;
        }
        try {
            tx.executeWithoutResult(s -> finish(in, graded));
        } catch (RuntimeException e) {
            log.error("Evaluation {}: storing the result failed", in.evaluationId(), e);
            fail(in.evaluationId(), "STORE_FAILED", graded.invocations());
        }
    }

    // ------------------------------------------------------------------ step 1: PENDING + input

    private GradingInput begin(UUID messageId, String consumer, UUID attemptId) {
        if (!inbox.firstTime(consumer, messageId)) return null;
        TaskAttempt attempt = attempts.findById(attemptId).orElse(null);
        if (Objects.isNull(attempt) || attempt.getStatus() != AttemptStatus.SUBMITTED) {
            log.warn(
                    "Evaluation of attempt {} ignored: attempt is {}",
                    attemptId,
                    Objects.isNull(attempt) ? "unknown" : attempt.getStatus());
            return null;
        }
        if (evaluations
                        .findByTaskAttemptIdAndStatus(attemptId, EvaluationStatus.PENDING)
                        .isPresent()
                || evaluations
                        .findByTaskAttemptIdAndStatus(attemptId, EvaluationStatus.COMPLETED)
                        .isPresent()) {
            log.info("Attempt {} already has a pending or effective evaluation: ignored", attemptId);
            return null;
        }
        LearningTask task = tasks.findById(attempt.getTaskId()).orElseThrow();
        RubricVersion rubric = rubrics.findById(task.getRubricVersionId()).orElseThrow();
        GradeScaleVersion scale = scales.findActive(GRADE_SCALE).orElseThrow();
        Enrollment enrollment = enrollments.findById(task.getEnrollmentId()).orElseThrow();
        Student student = students.findById(task.getStudentId()).orElseThrow();
        Evaluation e = evaluations.save(Evaluation.builder()
                .id(Ids.next())
                .householdId(task.getHouseholdId())
                .studentId(task.getStudentId())
                .subjectKind("TASK_ATTEMPT")
                .taskAttemptId(attemptId)
                .kind(EvaluationKind.PRIMARY)
                .status(EvaluationStatus.PENDING)
                .rubricVersionId(rubric.getId())
                .gradeScaleVersionId(scale.getId())
                .sampleCount(1)
                .evidence(JSON.createArrayNode())
                .itemResults(JSON.createArrayNode())
                .modelInvocationIds(new UUID[0])
                .startedAt(clock.instant())
                .build());

        Map<UUID, JsonNode> answers = responses.findByAttemptId(attemptId).stream()
                .filter(r -> Objects.nonNull(r.getResponse()))
                .collect(Collectors.toMap(AttemptItemResponse::getTaskItemId, AttemptItemResponse::getResponse));
        List<TaskItem> variantItems =
                items.findByTaskIdAndVariantNoOrderByOrdinal(task.getId(), attempt.getVariantNo());
        List<GradingInput.Item> gradingItems =
                variantItems.stream().map(i -> item(i, answers.get(i.getId()))).toList();
        BigDecimal independence = Independence.of(variantItems, hints.findByAttemptIdOrderByRequestedAt(attemptId));
        BigDecimal threshold = task.getCompletionCriteria().has("minTotal")
                ? task.getCompletionCriteria().get("minTotal").decimalValue()
                : scale.getPassThresholdDefault();
        Map<String, String> codes = new LinkedHashMap<>();
        errorCodes.findForSubject(enrollment.getSubjectId()).forEach(c -> codes.put(c.getCode(), c.getNameUk()));
        log.info(
                "Evaluation {} PENDING for attempt {} ({} items, {} answered)",
                e.getId(),
                attemptId,
                gradingItems.size(),
                answers.size());
        return new GradingInput(
                e.getId(),
                task.getHouseholdId(),
                task.getStudentId(),
                task.getId(),
                attemptId,
                enrollment.getSubjectId(),
                enrollment.getSubject().getNameUk(),
                enrollment.getGrade(),
                task.getDifficulty(),
                task.getTaskType().name(),
                task.getTitleUk(),
                task.getInstructionsUk(),
                gradingItems,
                rubric.getCriteria().stream()
                        .map(c -> new GradingInput.Criterion(
                                c.getId(), c.getCode(), c.getMaxPoints(), c.getPassMinPoints(), c.getScoringMode()))
                        .toList(),
                scale.getBands().stream()
                        .map(b -> new Scoring.Band(b.getGrade(), b.getMinScore()))
                        .toList(),
                threshold,
                codes,
                task.getCompetencies().stream()
                        .map(TaskCompetencyRef::getCompetencyId)
                        .toList(),
                Stream.of(student.getFirstName(), student.getLastName())
                        .filter(StringUtils::hasText)
                        .toList(),
                independence);
    }

    private static GradingInput.Item item(TaskItem i, JsonNode response) {
        return new GradingInput.Item(
                i.getId(),
                i.getOrdinal(),
                i.getItemType(),
                i.getCheckMode(),
                i.getPrompt(),
                i.getAnswerKey(),
                i.getPoints(),
                i.getCriterionCodes(),
                response);
    }

    // ------------------------------------------------------------------ step 2: grading (no transaction)

    /** One item's score as stored in {@code item_results}. */
    record ItemResult(
            UUID itemId,
            String[] criterionCodes,
            BigDecimal points,
            BigDecimal maxPoints,
            ScoringMode source,
            String justification,
            List<String> evidenceQuotes) {}

    record Graded(
            EvaluationStatus status,
            String inconclusiveReason,
            List<ItemResult> items,
            List<Scoring.CriterionScore> criteria,
            BigDecimal total,
            Integer grade12,
            EvaluationOutcome outcome,
            AnswerEvaluator.Result ai,
            List<UUID> invocations) {}

    Graded grade(GradingInput in) {
        List<GradingInput.Item> asked = in.items().stream()
                .filter(i -> i.checkMode() != CheckMode.DETERMINISTIC && StringUtils.hasText(i.text()))
                .toList();
        AnswerEvaluator.Result ai = asked.isEmpty() ? null : evaluator.evaluate(in, asked);
        List<UUID> invocations = Objects.isNull(ai) ? List.of() : ai.invocationIds();
        Map<String, EvaluationProposal.Item> proposed = Objects.isNull(ai)
                ? Map.of()
                : ai.proposal().items().stream()
                        .collect(Collectors.toMap(EvaluationProposal.Item::itemRef, Function.identity()));

        List<ItemResult> results = new ArrayList<>();
        for (GradingInput.Item i : in.items()) {
            if (i.checkMode() == CheckMode.DETERMINISTIC) {
                BigDecimal points = DeterministicGrader.score(i.type(), i.answerKey(), i.response(), i.maxPoints());
                results.add(new ItemResult(
                        i.id(), i.criterionCodes(), points, i.maxPoints(), ScoringMode.DETERMINISTIC, null, List.of()));
            } else {
                EvaluationProposal.Item p = proposed.get(i.ref());
                results.add(new ItemResult(
                        i.id(),
                        i.criterionCodes(),
                        Objects.isNull(p) ? zero() : p.points().setScale(DeterministicGrader.SCALE, RoundingMode.DOWN),
                        i.maxPoints(),
                        ScoringMode.AI,
                        Objects.isNull(p) ? "Відповіді немає." : p.justification(),
                        Objects.isNull(p) ? List.of() : p.evidenceQuotes()));
            }
        }
        if (Objects.nonNull(ai) && ai.verdict() != AnswerEvaluator.Verdict.ACCEPTED)
            return new Graded(
                    EvaluationStatus.INCONCLUSIVE,
                    ai.verdict().name(),
                    results,
                    List.of(),
                    null,
                    null,
                    null,
                    ai,
                    invocations);

        List<Scoring.Criterion> criteria = in.criteria().stream()
                .map(c -> new Scoring.Criterion(c.code(), c.maxPoints(), c.passMinPoints()))
                .toList();
        List<Scoring.CriterionScore> criterionScores;
        try {
            criterionScores = Scoring.criteria(
                    criteria,
                    results.stream()
                            .map(r -> new Scoring.ItemScore(r.criterionCodes(), r.points(), r.maxPoints()))
                            .toList());
        } catch (IllegalArgumentException e) {
            throw new AnswerEvaluator.EvaluationFailedException("RUBRIC_MISMATCH", e.getMessage(), invocations);
        }
        BigDecimal total = Scoring.total(criterionScores);
        return new Graded(
                EvaluationStatus.COMPLETED,
                null,
                results,
                criterionScores,
                total,
                Scoring.grade(total, in.bands()),
                Scoring.outcome(total, in.passThreshold(), criteria, criterionScores),
                ai,
                invocations);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(DeterministicGrader.SCALE);
    }

    // ------------------------------------------------------------------ step 3: store + publish

    private void finish(GradingInput in, Graded g) {
        Evaluation e = evaluations.findLockedById(in.evaluationId()).orElseThrow();
        if (e.getStatus() != EvaluationStatus.PENDING) {
            log.warn("Evaluation {} is {}, not PENDING: result dropped", e.getId(), e.getStatus());
            return;
        }
        AnswerEvaluator.Result ai = g.ai();
        e.setItemResults(itemResults(g.items()));
        e.setModelInvocationIds(g.invocations().toArray(UUID[]::new));
        e.setCompletedAt(clock.instant());
        if (Objects.nonNull(ai)) {
            e.setPromptVersion(AnswerEvaluator.PROMPT + "/" + AnswerEvaluator.PROMPT_VERSION);
            e.setRechecked(ai.rechecked());
            e.setSampleCount(ai.sampleCount());
            e.setSampleSpread(ai.sampleSpread());
            e.setRawAnalysisRef(ai.rawAnalysisRef());
            e.setDemonstratesUnderstanding(ai.proposal().demonstratesUnderstanding());
        }
        e.setConfidence(
                BigDecimal.valueOf(Objects.isNull(ai) ? 1.0 : ai.confidence()).setScale(3, RoundingMode.HALF_DOWN));

        if (g.status() == EvaluationStatus.INCONCLUSIVE) {
            e.setStatus(EvaluationStatus.INCONCLUSIVE);
            evaluations.saveAndFlush(e);
            String reason = "SAMPLES_DISAGREE".equals(g.inconclusiveReason()) ? "SAMPLES_DISAGREE" : "LOW_CONFIDENCE";
            events.inconclusive(e.getId(), e.getVersion(), in.studentId(), in.taskId(), in.attemptId(), reason);
            log.info("Evaluation {} INCONCLUSIVE ({})", e.getId(), reason);
            return;
        }

        Map<String, UUID> itemIdByRef =
                in.items().stream().collect(Collectors.toMap(GradingInput.Item::ref, GradingInput.Item::id));
        Map<UUID, String[]> codesByItem = in.items().stream()
                .collect(Collectors.toMap(
                        GradingInput.Item::id, i -> Objects.requireNonNullElse(i.criterionCodes(), new String[0])));
        String firstCriterion = in.criteria().getFirst().code();
        ArrayNode evidence = JSON.createArrayNode();
        for (ItemResult r : g.items())
            for (String quote : r.evidenceQuotes())
                evidence.addObject()
                        .put("itemId", r.itemId().toString())
                        .put("quote", quote)
                        .put(
                                "criterionCode",
                                codesByItem.get(r.itemId()).length > 0
                                        ? codesByItem.get(r.itemId())[0]
                                        : firstCriterion);

        e.setStatus(EvaluationStatus.COMPLETED);
        e.setTotalScore(g.total());
        e.setGrade12(g.grade12());
        e.setOutcome(g.outcome());
        e.setEvidence(evidence);
        e.setRecommendedNextAction(nextAction(g.outcome(), ai));
        e.setExplanationUk(explanation(g, ai));
        evaluations.saveAndFlush(e);

        Map<String, GradingInput.Criterion> criteria =
                in.criteria().stream().collect(Collectors.toMap(GradingInput.Criterion::code, Function.identity()));
        for (Scoring.CriterionScore s : g.criteria()) {
            GradingInput.Criterion c = criteria.get(s.code());
            scores.save(EvaluationCriterionScore.builder()
                    .evaluationId(e.getId())
                    .criterionId(c.id())
                    .points(s.points())
                    .maxPoints(s.maxPoints())
                    .source(source(c, g.items(), codesByItem))
                    .build());
        }
        if (Objects.nonNull(ai))
            for (EvaluationProposal.Error err : ai.proposal().errors())
                errors.save(EvaluationError.builder()
                        .id(Ids.next())
                        .evaluationId(e.getId())
                        .errorCode(err.code())
                        .taskItemId(itemIdByRef.get(err.itemRef()))
                        .quote(err.quote())
                        .correction(err.correction())
                        .explanationUk(err.explanationUk())
                        .severity(ErrorSeverity.valueOf(err.severity()))
                        .build());

        events.completed(new EvaluationEventProducer.Completed(
                e.getId(),
                e.getVersion(),
                in.studentId(),
                in.taskId(),
                in.attemptId(),
                g.outcome().name(),
                g.total(),
                g.grade12(),
                e.getSupersedesId(),
                in.competencyIds().stream()
                        .map(id -> new EvaluationEventProducer.EvidenceInput(
                                id,
                                g.total().divide(BigDecimal.valueOf(100), 4, RoundingMode.DOWN),
                                in.difficulty(),
                                in.independence(), // from Trainer hints (D-112)
                                in.taskType(),
                                Objects.isNull(ai) ? null : ai.proposal().demonstratesUnderstanding()))
                        .toList()));
        log.info(
                "Evaluation {} COMPLETED: total {}, grade {}, {}{}",
                e.getId(),
                g.total(),
                g.grade12(),
                g.outcome(),
                e.isRechecked() ? " (rechecked)" : "");
    }

    /** A criterion is DETERMINISTIC or AI by its items when its rubric mode is not COMPUTED. */
    private static ScoringMode source(
            GradingInput.Criterion c, List<ItemResult> items, Map<UUID, String[]> codesByItem) {
        ScoringMode mode = ScoringMode.valueOf(c.scoringMode());
        if (mode == ScoringMode.COMPUTED) return mode;
        boolean anyAi = items.stream()
                .filter(r -> {
                    String[] codes = codesByItem.get(r.itemId());
                    return codes.length == 0 || List.of(codes).contains(c.code());
                })
                .anyMatch(r -> r.source() == ScoringMode.AI);
        return anyAi ? ScoringMode.AI : ScoringMode.DETERMINISTIC;
    }

    static NextAction nextAction(EvaluationOutcome outcome, AnswerEvaluator.Result ai) {
        NextAction proposed =
                Objects.isNull(ai) ? null : NextAction.valueOf(ai.proposal().recommendedNextAction());
        if (outcome == EvaluationOutcome.PASS) return NextAction.ADVANCE;
        return proposed == NextAction.REMEDIAL ? NextAction.REMEDIAL : NextAction.REWORK;
    }

    static String explanation(Graded g, AnswerEvaluator.Result ai) {
        long full = g.items().stream()
                .filter(r -> r.points().compareTo(r.maxPoints()) >= 0)
                .count();
        String counted =
                "Правильно виконано завдань: " + full + " з " + g.items().size() + ".";
        if (Objects.nonNull(ai))
            return counted + " " + ai.proposal().feedbackUk().strip();
        return counted
                + (g.outcome() == EvaluationOutcome.PASS
                        ? " Добра робота!"
                        : " Переглянь завдання з помилками і спробуй ще раз.");
    }

    private static ArrayNode itemResults(List<ItemResult> results) {
        ArrayNode out = JSON.createArrayNode();
        for (ItemResult r : results) {
            ObjectNode o = out.addObject()
                    .put("itemId", r.itemId().toString())
                    .put("points", r.points())
                    .put("maxPoints", r.maxPoints())
                    .put("source", r.source().name());
            if (Objects.nonNull(r.justification())) o.put("justification", r.justification());
            ArrayNode quotes = o.putArray("evidenceQuotes");
            r.evidenceQuotes().forEach(quotes::add);
        }
        return out;
    }

    private void fail(UUID evaluationId, String code, List<UUID> invocations) {
        try {
            tx.executeWithoutResult(s -> {
                Evaluation e = evaluations.findLockedById(evaluationId).orElseThrow();
                if (e.getStatus() != EvaluationStatus.PENDING) return;
                markFailed(e, code, invocations);
            });
        } catch (RuntimeException ex) {
            log.error("Evaluation {} could not be marked FAILED_TECHNICAL", evaluationId, ex);
        }
    }

    private void markFailed(Evaluation e, String code, List<UUID> invocations) {
        TaskAttempt attempt = attempts.findById(e.getTaskAttemptId()).orElseThrow();
        e.setStatus(EvaluationStatus.FAILED_TECHNICAL);
        e.setFailureCode(code);
        e.setCompletedAt(clock.instant());
        if (!invocations.isEmpty()) e.setModelInvocationIds(invocations.toArray(UUID[]::new));
        evaluations.saveAndFlush(e);
        events.inconclusive(
                e.getId(), e.getVersion(), e.getStudentId(), attempt.getTaskId(), attempt.getId(), "TECHNICAL");
        log.warn("Evaluation {} FAILED_TECHNICAL ({})", e.getId(), code);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void failInterrupted() {
        // no request at startup: the outbox needs a context, so each one runs as the system in its household
        for (Evaluation pending : evaluations.findByStatus(EvaluationStatus.PENDING))
            RequestContext.runAs(
                    new RequestContext.Context(Actor.system("assessment"), pending.getHouseholdId(), Ids.next()),
                    () -> tx.executeWithoutResult(s -> {
                        Evaluation e = evaluations.findById(pending.getId()).orElseThrow();
                        log.warn("Evaluation {} was PENDING at startup: interrupted", e.getId());
                        markFailed(e, "INTERRUPTED", List.of());
                    }));
    }

    // ------------------------------------------------------------------ parent retry

    @Override
    @Transactional
    public void retry(UUID attemptId) {
        TaskAttempt attempt = attempts.findById(attemptId)
                .filter(a -> tasks.findByIdAndHouseholdId(a.getTaskId(), RequestContext.householdId())
                        .isPresent())
                .orElseThrow(() -> notFound("TaskAttempt"));
        Evaluation latest = evaluations
                .findFirstByTaskAttemptIdOrderByStartedAtDesc(attemptId)
                .orElse(null);
        throwIf(
                attempt.getStatus() != AttemptStatus.SUBMITTED
                        || Objects.isNull(latest)
                        || !Set.of(EvaluationStatus.FAILED_TECHNICAL, EvaluationStatus.INCONCLUSIVE)
                                .contains(latest.getStatus()),
                ErrorCode.EVALUATION_NOT_RETRYABLE);
        events.runAgain(attemptId);
        audit.record(AuditEntry.of(
                "EVALUATION_RETRY_REQUESTED",
                "TaskAttempt",
                attemptId,
                Map.of(
                        "previousEvaluationId",
                        latest.getId().toString(),
                        "previousStatus",
                        latest.getStatus().name())));
        log.info("Evaluation of attempt {} requested again after {}", attemptId, latest.getStatus());
    }

    // ------------------------------------------------------------------ queries

    @Override
    @Transactional(readOnly = true)
    public StudentEvaluationResponse forStudent(UUID attemptId) {
        TaskAttempt attempt = attempts.findOwned(
                        attemptId, RequestContext.actor().uuid())
                .filter(a -> a.getStatus() != AttemptStatus.DRAFT)
                .orElseThrow(() -> notFound("Evaluation"));
        Evaluation e = shown(evaluations.findByTaskAttemptIdInOrderByStartedAtDesc(List.of(attemptId)))
                .get(attemptId);
        if (Objects.isNull(e)) return mapper.pendingForStudent(attempt.getId());
        return mapper.forStudent(e, errors.findByEvaluation(e.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ParentEvaluationResponse> forParent(Collection<UUID> attemptIds) {
        if (attemptIds.isEmpty()) return Map.of();
        Map<UUID, ParentEvaluationResponse> out = new HashMap<>();
        shown(evaluations.findByTaskAttemptIdInOrderByStartedAtDesc(attemptIds))
                .forEach((attemptId, e) -> out.put(
                        attemptId,
                        mapper.forParent(
                                e,
                                scores.findByEvaluation(e.getId()),
                                errors.findByEvaluation(e.getId()),
                                Set.of(EvaluationStatus.FAILED_TECHNICAL, EvaluationStatus.INCONCLUSIVE)
                                        .contains(e.getStatus()))));
        return out;
    }

    /** Per attempt: the effective (COMPLETED) evaluation, otherwise the latest one. */
    private static Map<UUID, Evaluation> shown(List<Evaluation> newestFirst) {
        Map<UUID, Evaluation> out = new HashMap<>();
        for (Evaluation e : newestFirst) {
            Evaluation current = out.get(e.getTaskAttemptId());
            if (Objects.isNull(current)
                    || (current.getStatus() != EvaluationStatus.COMPLETED
                            && e.getStatus() == EvaluationStatus.COMPLETED)) out.put(e.getTaskAttemptId(), e);
        }
        return out;
    }
}
