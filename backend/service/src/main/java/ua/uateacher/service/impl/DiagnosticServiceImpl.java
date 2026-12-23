package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;
import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.domain.DeterministicGrader;
import ua.uateacher.common.domain.DiagnosticSelector;
import ua.uateacher.common.domain.DiagnosticStatus;
import ua.uateacher.common.domain.EnrollmentStatus;
import ua.uateacher.common.domain.EvaluationKind;
import ua.uateacher.common.domain.EvaluationOutcome;
import ua.uateacher.common.domain.EvaluationStatus;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.common.domain.NextAction;
import ua.uateacher.common.domain.Scoring;
import ua.uateacher.common.domain.ScoringMode;
import ua.uateacher.common.domain.TaskType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.DiagnosticSessionResponse;
import ua.uateacher.contract.student.model.DiagnosticCurrentResponse;
import ua.uateacher.contract.student.model.DiagnosticTopic;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.contract.student.model.StudentDiagnosticSession;
import ua.uateacher.messaging.producer.DiagnosticEventProducer;
import ua.uateacher.messaging.producer.EvaluationEventProducer;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;
import ua.uateacher.persistence.jpa.entity.DiagnosticItem;
import ua.uateacher.persistence.jpa.entity.DiagnosticSession;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.Evaluation;
import ua.uateacher.persistence.jpa.entity.EvaluationCriterionScore;
import ua.uateacher.persistence.jpa.entity.GradeScaleVersion;
import ua.uateacher.persistence.jpa.entity.RubricVersion;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.DiagnosticItemRepository;
import ua.uateacher.persistence.jpa.repository.DiagnosticSessionRepository;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.EvaluationCriterionScoreRepository;
import ua.uateacher.persistence.jpa.repository.EvaluationRepository;
import ua.uateacher.persistence.jpa.repository.GradeScaleVersionRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.RubricVersionRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.DiagnosticItemGenerator;
import ua.uateacher.service.DiagnosticService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.TaskGenerator.GenerationFailedException;
import ua.uateacher.service.config.properties.DiagnosticProperties;
import ua.uateacher.service.mapper.DiagnosticMapper;
import ua.uateacher.service.model.TaskContextPack;
import ua.uateacher.service.support.TaskItemContent;
import ua.uateacher.service.validation.AnswerValidator;

/**
 * The diagnostic (ARCH-01 §6.3, D-109): the next competency comes from {@link DiagnosticSelector}, replayed from the
 * answers; the assessment agent writes one key-checked question for it at a time (a job, so the student waits a few
 * seconds between questions); each answer is graded by code at once and stored as an evaluation of the item, which
 * becomes DIAGNOSTIC evidence through {@code assessment.evaluation.completed}. The student gets no feedback on
 * correctness. The session completes when the selector has nothing left or the item budget is used up.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DiagnosticServiceImpl implements DiagnosticService {
    static final String GENERATE_CONSUMER = "assessment.diagnostic-item-generate";
    static final String ENROLLMENT_CONSUMER = "assessment.enrollment-changed";
    static final String GRADE_SCALE = "UA_12";
    static final Duration RESUME_AFTER = Duration.ofSeconds(60);
    private static final int MATERIAL_CHARS = 6000;
    private static final JsonMapper JSON = JsonMapper.shared();

    private final DiagnosticSessionRepository sessions;
    private final DiagnosticItemRepository items;
    private final EnrollmentRepository enrollments;
    private final StudentRepository students;
    private final CompetencyRepository competencies;
    private final CompetencyDependencyRepository dependencies;
    private final LearningMaterialRepository materials;
    private final RubricVersionRepository rubrics;
    private final GradeScaleVersionRepository scales;
    private final EvaluationRepository evaluations;
    private final EvaluationCriterionScoreRepository scores;
    private final DiagnosticItemGenerator generator;
    private final AnswerValidator answers;
    private final InboxService inbox;
    private final DiagnosticEventProducer events;
    private final EvaluationEventProducer evaluationEvents;
    private final AuditService audit;
    private final DiagnosticMapper mapper;
    private final DiagnosticProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    // ------------------------------------------------------------------ starting

    @Override
    @Transactional
    public DiagnosticSessionResponse start(UUID studentId, UUID enrollmentId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        Enrollment enrollment = enrollments
                .findById(enrollmentId)
                .filter(e ->
                        e.getStudentId().equals(studentId) && e.getHouseholdId().equals(householdId))
                .orElseThrow(() -> notFound("Enrollment"));
        throwIf(
                enrollment.getStatus() != EnrollmentStatus.ACTIVE,
                ErrorCode.INVALID_STATE,
                "Enrollment",
                enrollment.getStatus());
        throwIf(graph(enrollment).competencies().isEmpty(), ErrorCode.DIAGNOSTIC_NOTHING_TO_ASSESS);
        Optional<DiagnosticSession> previous =
                sessions.findByEnrollmentIdAndStatus(enrollmentId, DiagnosticStatus.IN_PROGRESS);
        previous.ifPresent(p -> {
            p.setStatus(DiagnosticStatus.ABANDONED);
            p.setGeneratingSince(null);
            sessions.saveAndFlush(p);
            log.info("Diagnostic session {} abandoned by a restart", p.getId());
        });
        DiagnosticSession s = open(enrollment);
        audit.record(AuditEntry.of(
                "DIAGNOSTIC_STARTED",
                "DiagnosticSession",
                s.getId(),
                previous.<Map<String, String>>map(
                                p -> Map.of("abandonedSessionId", p.getId().toString()))
                        .orElse(Map.of())));
        return mapper.forParent(s, enrollment.getSubject().getNameUk(), List.of());
    }

    @Override
    @Transactional
    public void onEnrollmentChanged(UUID messageId, UUID enrollmentId, String change) {
        if (!inbox.firstTime(ENROLLMENT_CONSUMER, messageId)) return;
        if (!"STARTED".equals(change) || !props.autoStartOn()) return;
        Enrollment enrollment = enrollments.findById(enrollmentId).orElse(null);
        if (Objects.isNull(enrollment) || enrollment.getStatus() != EnrollmentStatus.ACTIVE) return;
        if (sessions.findByEnrollmentIdAndStatus(enrollmentId, DiagnosticStatus.IN_PROGRESS)
                .isPresent()) return;
        if (graph(enrollment).competencies().isEmpty()) {
            log.info("Enrollment {} started without active competencies: no diagnostic", enrollmentId);
            return;
        }
        open(enrollment);
    }

    private DiagnosticSession open(Enrollment enrollment) {
        DiagnosticSession s = sessions.saveAndFlush(DiagnosticSession.builder()
                .id(Ids.next())
                .householdId(enrollment.getHouseholdId())
                .studentId(enrollment.getStudentId())
                .enrollmentId(enrollment.getId())
                .status(DiagnosticStatus.IN_PROGRESS)
                .itemBudget(props.budget())
                .selectionAlgorithmVersion(DiagnosticSelector.VERSION)
                .preferredNodeIds(new UUID[0])
                .startedAt(clock.instant())
                .build());
        log.info(
                "Diagnostic session {} opened for enrollment {} ({} items)",
                s.getId(),
                enrollment.getId(),
                s.getItemBudget());
        return s;
    }

    // ------------------------------------------------------------------ the student's steps

    @Override
    @Transactional(readOnly = true)
    public DiagnosticCurrentResponse current() {
        return new DiagnosticCurrentResponse(
                sessions
                        .findByStudentIdAndStatusOrderByStartedAt(
                                RequestContext.actor().uuid(), DiagnosticStatus.IN_PROGRESS)
                        .stream()
                        .findFirst()
                        .map(this::studentView)
                        .orElse(null));
    }

    @Override
    @Transactional
    public StudentDiagnosticSession selfReport(UUID sessionId, List<UUID> nodeIds) {
        DiagnosticSession s = owned(sessionId);
        throwIf(Objects.nonNull(s.getSelfReportedAt()), ErrorCode.INVALID_STATE, "DiagnosticSession", "SELF_REPORTED");
        Set<UUID> topics = topics(s.getEnrollment(), graph(s.getEnrollment())).stream()
                .map(DiagnosticTopic::nodeId)
                .collect(Collectors.toSet());
        List<UUID> chosen = Objects.requireNonNullElse(nodeIds, List.<UUID>of()).stream()
                .filter(topics::contains)
                .distinct()
                .toList();
        s.setPreferredNodeIds(chosen.toArray(UUID[]::new));
        s.setSelfReportedAt(clock.instant());
        log.info("Diagnostic session {}: self-report with {} topic(s)", s.getId(), chosen.size());
        advance(s);
        return studentView(s);
    }

    @Override
    @Transactional
    public StudentDiagnosticSession answer(UUID sessionId, UUID itemId, ItemAnswer answer) {
        DiagnosticSession s = owned(sessionId);
        DiagnosticItem item = items.findById(itemId)
                .filter(i -> i.getSessionId().equals(s.getId()))
                .orElseThrow(() -> notFound("DiagnosticItem"));
        throwIf(Objects.nonNull(item.getAnsweredAt()), ErrorCode.INVALID_STATE, "DiagnosticItem", "ANSWERED");
        JsonNode response = answers.normalize(item.getItemType(), item.getPrompt(), answer);
        throwIfInvalid(Objects.isNull(response), "answer", "REQUIRED");

        BigDecimal points =
                DeterministicGrader.score(item.getItemType(), item.getAnswerKey(), response, item.getPoints());
        Instant now = clock.instant();
        Graded g = grade(s, item, points);
        item.setResponse(response);
        item.setPassed(g.outcome() == EvaluationOutcome.PASS);
        item.setAnsweredAt(now);
        items.saveAndFlush(item);
        store(s, item, g);
        log.info("Diagnostic session {}: item {} answered ({})", s.getId(), item.getOrdinal(), g.outcome());
        advance(s);
        return studentView(s);
    }

    @Override
    @Transactional
    public StudentDiagnosticSession resume(UUID sessionId) {
        DiagnosticSession s = owned(sessionId);
        boolean stuck = Objects.nonNull(s.getGeneratingSince())
                && s.getGeneratingSince().plus(RESUME_AFTER).isBefore(clock.instant());
        boolean open = items.findBySessionIdAndAnsweredAtIsNull(s.getId()).isPresent();
        if (Objects.nonNull(s.getSelfReportedAt()) && !open && (Objects.nonNull(s.getFailureCode()) || stuck)) {
            log.info("Diagnostic session {} resumed after {}", s.getId(), stuck ? "a long wait" : s.getFailureCode());
            advance(s);
        }
        return studentView(s);
    }

    private DiagnosticSession owned(UUID sessionId) {
        DiagnosticSession s = sessions.findLockedById(sessionId)
                .filter(x -> x.getStudentId().equals(RequestContext.actor().uuid()))
                .orElseThrow(() -> notFound("DiagnosticSession"));
        throwIf(
                s.getStatus() != DiagnosticStatus.IN_PROGRESS,
                ErrorCode.INVALID_STATE,
                "DiagnosticSession",
                s.getStatus());
        return s;
    }

    /** Asks for the next item, or completes the session when the selector has nothing left. */
    private void advance(DiagnosticSession s) {
        Optional<DiagnosticSelector.Pick> pick = pick(s, graph(s.getEnrollment()));
        if (pick.isEmpty()) {
            complete(s);
            return;
        }
        s.setGeneratingSince(clock.instant());
        s.setFailureCode(null);
        sessions.saveAndFlush(s);
        events.requestItem(s.getId());
    }

    private void complete(DiagnosticSession s) {
        int answered = (int) items.findBySessionIdOrderByOrdinal(s.getId()).stream()
                .filter(i -> Objects.nonNull(i.getAnsweredAt()))
                .count();
        s.setStatus(DiagnosticStatus.COMPLETED);
        s.setCompletedAt(clock.instant());
        s.setGeneratingSince(null);
        s.setFailureCode(null);
        sessions.saveAndFlush(s);
        Enrollment e = s.getEnrollment();
        events.completed(
                s.getId(), s.getVersion(), s.getStudentId(), e.getSubject().getCode(), e.getId(), answered);
        log.info("Diagnostic session {} completed after {} item(s)", s.getId(), answered);
    }

    // ------------------------------------------------------------------ writing the next item (job)

    private record Planned(
            UUID sessionId,
            UUID itemId,
            int ordinal,
            DiagnosticSelector.Pick pick,
            DiagnosticItemGenerator.Request request) {}

    @Override
    public void onGenerate(UUID messageId, UUID sessionId) {
        Planned plan = tx.execute(t -> plan(messageId, sessionId));
        if (Objects.isNull(plan)) return;
        DiagnosticItemGenerator.Accepted accepted;
        try {
            accepted = generator.generate(plan.request(), plan.itemId());
        } catch (GenerationFailedException e) {
            log.warn("Diagnostic session {}: item could not be written: {} ({})", sessionId, e.code(), e.getMessage());
            failed(sessionId, e.code());
            return;
        } catch (RuntimeException e) {
            log.error("Diagnostic session {}: item generation failed", sessionId, e);
            failed(sessionId, "ERROR");
            return;
        }
        tx.executeWithoutResult(t -> storeItem(plan, accepted));
    }

    private Planned plan(UUID messageId, UUID sessionId) {
        if (!inbox.firstTime(GENERATE_CONSUMER, messageId)) return null;
        DiagnosticSession s = sessions.findLockedById(sessionId).orElse(null);
        if (Objects.isNull(s) || s.getStatus() != DiagnosticStatus.IN_PROGRESS) return null;
        List<DiagnosticItem> asked = items.findBySessionIdOrderByOrdinal(s.getId());
        if (asked.stream().anyMatch(i -> Objects.isNull(i.getAnsweredAt()))) {
            log.debug("Diagnostic session {} already has an open item", s.getId());
            return null;
        }
        Graph graph = graph(s.getEnrollment());
        Optional<DiagnosticSelector.Pick> pick = pick(s, graph);
        if (pick.isEmpty()) {
            complete(s);
            return null;
        }
        Enrollment e = s.getEnrollment();
        Competency c = graph.competencies().get(pick.get().competencyId());
        Student student = students.findById(s.getStudentId()).orElseThrow();
        List<TaskContextPack.Material> grounding =
                materials.lessonsFor(s.getHouseholdId(), e.getSubjectId(), c.getId()).stream()
                        .limit(1)
                        .map(m -> new TaskContextPack.Material(
                                m.getId(), "LESSON", m.getLabel(), m.getTitle(), truncate(m.getTextContent())))
                        .toList();
        // the whole item as the student saw it: a follow-up must not reuse its words or examples (UATCHR-0045)
        List<DiagnosticItemGenerator.Asked> previous = asked.stream()
                .filter(i -> i.getCompetencyId().equals(c.getId()))
                .map(i -> new DiagnosticItemGenerator.Asked(
                        i.getPrompt().path("text").asString(""),
                        i.getPrompt()
                                .path("options")
                                .valueStream()
                                .map(JsonNode::asString)
                                .toList()))
                .toList();
        return new Planned(
                s.getId(),
                Ids.next(),
                asked.size() + 1,
                pick.get(),
                new DiagnosticItemGenerator.Request(
                        c.getId(),
                        c.getCode(),
                        c.getStatement(),
                        e.getSubject().getNameUk(),
                        e.getGrade(),
                        pick.get().difficulty(),
                        grounding,
                        previous,
                        Stream.of(student.getFirstName(), student.getLastName())
                                .filter(StringUtils::hasText)
                                .toList()));
    }

    private void storeItem(Planned plan, DiagnosticItemGenerator.Accepted accepted) {
        DiagnosticSession s = sessions.findLockedById(plan.sessionId()).orElseThrow();
        List<DiagnosticItem> asked = items.findBySessionIdOrderByOrdinal(s.getId());
        if (s.getStatus() != DiagnosticStatus.IN_PROGRESS
                || asked.size() + 1 != plan.ordinal()
                || asked.stream().anyMatch(i -> Objects.isNull(i.getAnsweredAt()))) {
            log.info("Diagnostic session {} moved on while item {} was written: dropped", s.getId(), plan.ordinal());
            return;
        }
        var it = accepted.item();
        ItemType type = ItemType.valueOf(it.type());
        items.saveAndFlush(DiagnosticItem.builder()
                .id(plan.itemId())
                .sessionId(s.getId())
                .ordinal(plan.ordinal())
                .competencyId(plan.pick().competencyId())
                .difficulty(plan.pick().difficulty())
                .itemType(type)
                .prompt(TaskItemContent.prompt(it))
                .answerKey(TaskItemContent.answerKey(it))
                .checkMode(CheckMode.DETERMINISTIC)
                .points(BigDecimal.ONE)
                .generatedRef(accepted.traceId())
                .selectionReason(plan.pick().reason())
                .createdAt(clock.instant())
                .build());
        s.setGeneratingSince(null);
        s.setFailureCode(null);
        sessions.saveAndFlush(s);
    }

    private void failed(UUID sessionId, String code) {
        try {
            tx.executeWithoutResult(t -> sessions.findLockedById(sessionId)
                    .filter(s -> s.getStatus() == DiagnosticStatus.IN_PROGRESS)
                    .ifPresent(s -> {
                        s.setGeneratingSince(null);
                        s.setFailureCode(code);
                        sessions.saveAndFlush(s);
                    }));
        } catch (RuntimeException e) {
            log.error("Diagnostic session {}: failure {} not recorded", sessionId, code, e);
        }
    }

    private static String truncate(String text) {
        String t = Objects.requireNonNullElse(text, "");
        return t.length() <= MATERIAL_CHARS ? t : t.substring(0, MATERIAL_CHARS);
    }

    // ------------------------------------------------------------------ grading (A1: computed by code)

    private record Graded(
            RubricVersion rubric,
            GradeScaleVersion scale,
            List<Scoring.CriterionScore> criteria,
            BigDecimal total,
            int grade12,
            EvaluationOutcome outcome,
            BigDecimal points) {}

    private Graded grade(DiagnosticSession s, DiagnosticItem item, BigDecimal points) {
        Enrollment e = s.getEnrollment();
        RubricVersion rubric =
                rubrics.findActive(s.getHouseholdId(), e.getSubjectId(), TaskType.LESSON_EXERCISE).stream()
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException(
                                "No active lesson-exercise rubric for subject " + e.getSubjectId()));
        GradeScaleVersion scale = scales.findActive(GRADE_SCALE).orElseThrow();
        List<Scoring.Criterion> criteria = rubric.getCriteria().stream()
                .map(c -> new Scoring.Criterion(c.getCode(), c.getMaxPoints(), c.getPassMinPoints()))
                .toList();
        List<Scoring.CriterionScore> criterionScores =
                Scoring.criteria(criteria, List.of(new Scoring.ItemScore(null, points, item.getPoints())));
        BigDecimal total = Scoring.total(criterionScores);
        List<Scoring.Band> bands = scale.getBands().stream()
                .map(b -> new Scoring.Band(b.getGrade(), b.getMinScore()))
                .toList();
        return new Graded(
                rubric,
                scale,
                criterionScores,
                total,
                Scoring.grade(total, bands),
                Scoring.outcome(total, scale.getPassThresholdDefault(), criteria, criterionScores),
                points);
    }

    private void store(DiagnosticSession s, DiagnosticItem item, Graded g) {
        Instant now = clock.instant();
        boolean pass = g.outcome() == EvaluationOutcome.PASS;
        Evaluation e = evaluations.saveAndFlush(Evaluation.builder()
                .id(Ids.next())
                .householdId(s.getHouseholdId())
                .studentId(s.getStudentId())
                .subjectKind("DIAGNOSTIC_ITEM")
                .diagnosticItemId(item.getId())
                .kind(EvaluationKind.PRIMARY)
                .status(EvaluationStatus.COMPLETED)
                .rubricVersionId(g.rubric().getId())
                .gradeScaleVersionId(g.scale().getId())
                .totalScore(g.total())
                .grade12(g.grade12())
                .outcome(g.outcome())
                .confidence(BigDecimal.ONE.setScale(3))
                .sampleCount(1)
                .explanationUk(
                        pass
                                ? "Діагностичне питання: відповідь правильна."
                                : "Діагностичне питання: відповідь неправильна.")
                .recommendedNextAction(NextAction.NONE)
                .evidence(JSON.createArrayNode())
                .itemResults(itemResults(item, g))
                .modelInvocationIds(new UUID[0])
                .startedAt(now)
                .completedAt(now)
                .build());
        Map<String, UUID> criterionIds = new HashMap<>();
        g.rubric().getCriteria().forEach(c -> criterionIds.put(c.getCode(), c.getId()));
        Map<String, String> modes = new HashMap<>();
        g.rubric().getCriteria().forEach(c -> modes.put(c.getCode(), c.getScoringMode()));
        for (Scoring.CriterionScore cs : g.criteria())
            scores.save(EvaluationCriterionScore.builder()
                    .evaluationId(e.getId())
                    .criterionId(criterionIds.get(cs.code()))
                    .points(cs.points())
                    .maxPoints(cs.maxPoints())
                    .source(
                            ScoringMode.valueOf(modes.get(cs.code())) == ScoringMode.COMPUTED
                                    ? ScoringMode.COMPUTED
                                    : ScoringMode.DETERMINISTIC)
                    .build());
        evaluationEvents.completed(new EvaluationEventProducer.Completed(
                e.getId(),
                e.getVersion(),
                s.getStudentId(),
                null,
                null,
                g.outcome().name(),
                g.total(),
                g.grade12(),
                null,
                List.of(new EvaluationEventProducer.EvidenceInput(
                        item.getCompetencyId(),
                        g.total().divide(BigDecimal.valueOf(100), 4, RoundingMode.DOWN),
                        item.getDifficulty(),
                        BigDecimal.ONE, // exam mode: no hints
                        "DIAGNOSTIC",
                        null)),
                "DIAGNOSTIC",
                s.getId()));
    }

    private static JsonNode itemResults(DiagnosticItem item, Graded g) {
        var out = JSON.createArrayNode();
        out.addObject()
                .put("itemId", item.getId().toString())
                .put("points", g.points())
                .put("maxPoints", item.getPoints())
                .put("source", ScoringMode.DETERMINISTIC.name())
                .putArray("evidenceQuotes");
        return out;
    }

    // ------------------------------------------------------------------ the competency graph

    /** ACTIVE competencies of the enrollment's curriculum subject, with the closure of their REQUIRED prerequisites. */
    private record Graph(
            Map<UUID, Competency> competencies, List<DiagnosticSelector.Edge> edges, Map<UUID, Integer> order) {}

    private Graph graph(Enrollment enrollment) {
        Map<UUID, Competency> all = new LinkedHashMap<>();
        competencies.findByCurriculumSubjectIdOrderByCode(enrollment.getCurriculumSubjectId()).stream()
                .filter(c -> c.getStatus() == CurriculumVersionStatus.ACTIVE)
                .forEach(c -> all.put(c.getId(), c));
        List<DiagnosticSelector.Edge> edges = new ArrayList<>();
        Set<UUID> frontier = new HashSet<>(all.keySet());
        Set<UUID> expanded = new HashSet<>();
        for (int depth = 0; depth < 12 && !frontier.isEmpty(); depth++) {
            expanded.addAll(frontier);
            Set<UUID> next = new HashSet<>();
            for (CompetencyDependency d : dependencies.findRequiredOf(frontier)) {
                Competency p = d.getPrerequisite();
                if (p.getStatus() != CurriculumVersionStatus.ACTIVE) continue;
                edges.add(new DiagnosticSelector.Edge(d.getCompetencyId(), p.getId()));
                if (all.putIfAbsent(p.getId(), p) == null && !expanded.contains(p.getId())) next.add(p.getId());
            }
            frontier = next;
        }
        List<Competency> sorted = all.values().stream()
                .sorted(Comparator.comparingInt(Competency::getGrade)
                        .thenComparing((Competency c) -> c.getNode().getPath(), DiagnosticServiceImpl::comparePaths)
                        .thenComparing(Competency::getCode))
                .toList();
        Map<UUID, Integer> order = new HashMap<>();
        for (int i = 0; i < sorted.size(); i++) order.put(sorted.get(i).getId(), i);
        return new Graph(all, edges, order);
    }

    /** Node paths such as {@code 1.10} after {@code 1.9}. */
    static int comparePaths(String a, String b) {
        String[] x = Objects.requireNonNullElse(a, "").split("\\.");
        String[] y = Objects.requireNonNullElse(b, "").split("\\.");
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            int c = segment(x[i]) != segment(y[i])
                    ? Integer.compare(segment(x[i]), segment(y[i]))
                    : x[i].compareTo(y[i]);
            if (c != 0) return c;
        }
        return Integer.compare(x.length, y.length);
    }

    private static int segment(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    private Optional<DiagnosticSelector.Pick> pick(DiagnosticSession s, Graph g) {
        Set<UUID> nodes = Set.of(s.getPreferredNodeIds());
        Set<UUID> preferred = g.competencies().values().stream()
                .filter(c -> nodes.contains(c.getNodeId()))
                .map(Competency::getId)
                .collect(Collectors.toSet());
        List<DiagnosticSelector.Result> results = items.findBySessionIdOrderByOrdinal(s.getId()).stream()
                .filter(i -> Objects.nonNull(i.getAnsweredAt()))
                .map(i -> new DiagnosticSelector.Result(i.getCompetencyId(), i.getPassed()))
                .toList();
        return DiagnosticSelector.next(
                g.competencies().values().stream()
                        .map(c -> new DiagnosticSelector.Competency(
                                c.getId(), c.getGrade(), g.order().get(c.getId())))
                        .toList(),
                g.edges(),
                s.getEnrollment().getGrade(),
                preferred,
                results,
                s.getItemBudget());
    }

    /** The topics of the grade-level competencies, for the self-report. */
    private List<DiagnosticTopic> topics(Enrollment e, Graph g) {
        Map<UUID, DiagnosticTopic> out = new LinkedHashMap<>();
        g.competencies().values().stream()
                .filter(c -> c.getGrade() == e.getGrade())
                .sorted(Comparator.comparingInt(c -> g.order().get(c.getId())))
                .forEach(c -> out.putIfAbsent(
                        c.getNodeId(),
                        new DiagnosticTopic(c.getNodeId(), c.getNode().getTitle())));
        return List.copyOf(out.values());
    }

    // ------------------------------------------------------------------ views

    private StudentDiagnosticSession studentView(DiagnosticSession s) {
        Enrollment e = s.getEnrollment();
        List<DiagnosticTopic> topics =
                Objects.isNull(s.getSelfReportedAt()) && s.getStatus() == DiagnosticStatus.IN_PROGRESS
                        ? topics(e, graph(e))
                        : List.of();
        return mapper.forStudent(s, e.getSubject().getNameUk(), items.findBySessionIdOrderByOrdinal(s.getId()), topics);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DiagnosticSessionResponse> list(UUID studentId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        List<DiagnosticSession> found =
                sessions.findByStudentIdAndHouseholdIdOrderByStartedAtDesc(studentId, householdId);
        Map<UUID, List<DiagnosticItem>> bySession =
                items
                        .findBySessionIdInOrderByOrdinal(
                                found.stream().map(DiagnosticSession::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(DiagnosticItem::getSessionId));
        return found.stream()
                .map(s -> mapper.forParent(
                        s, s.getEnrollment().getSubject().getNameUk(), bySession.getOrDefault(s.getId(), List.of())))
                .toList();
    }
}
