package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.EvidenceSource;
import ua.uateacher.common.domain.EvidenceStatus;
import ua.uateacher.common.domain.MasteryCalculator;
import ua.uateacher.common.domain.MasteryChangeCause;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.CompetencyMasteryResponse;
import ua.uateacher.contract.model.KnowledgeMapResponse;
import ua.uateacher.messaging.producer.KnowledgeEventProducer;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyEvidence;
import ua.uateacher.persistence.jpa.entity.MasteryAlgorithm;
import ua.uateacher.persistence.jpa.entity.StudentCompetency;
import ua.uateacher.persistence.jpa.entity.StudentCompetencyHistory;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyEvidenceRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.KnowledgeMapRepository;
import ua.uateacher.persistence.jpa.repository.MasteryAlgorithmRepository;
import ua.uateacher.persistence.jpa.repository.StudentCompetencyHistoryRepository;
import ua.uateacher.persistence.jpa.repository.StudentCompetencyRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.KnowledgeService;
import ua.uateacher.service.mapper.KnowledgeMapper;

/**
 * Evidence → mastery (ARCH-01 §5, D-106). The projection row of a competency is recomputed from all ACTIVE evidence of
 * its lineage group in the transaction that changes the evidence (K2); events go through the outbox in the same
 * transaction.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeServiceImpl implements KnowledgeService {
    static final String CONSUMER = "knowledge.evaluation-completed";
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Set<MasteryLevel> HELD = Set.of(MasteryLevel.PROFICIENT, MasteryLevel.MASTERED);

    private final CompetencyEvidenceRepository evidence;
    private final StudentCompetencyRepository projection;
    private final StudentCompetencyHistoryRepository history;
    private final MasteryAlgorithmRepository algorithms;
    private final KnowledgeMapRepository maps;
    private final CompetencyRepository competencies;
    private final CompetencyDependencyRepository dependencies;
    private final StudentRepository students;
    private final InboxService inbox;
    private final KnowledgeEventProducer events;
    private final KnowledgeMapper mapper;
    private final TransactionTemplate tx;
    private final Clock clock;

    private record Algorithm(String version, MasteryCalculator.Params params) {}

    // ------------------------------------------------------------------ evidence

    @Override
    @Transactional
    public void onEvaluationCompleted(EvaluationCompleted e) {
        if (!inbox.firstTime(CONSUMER, e.messageId())) {
            log.debug("Event {} already consumed by {}", e.messageId(), CONSUMER);
            return;
        }
        if (Objects.isNull(e.studentId()) || Objects.isNull(e.evaluationId())) {
            log.warn("Evaluation event {} without a student or evaluation: skipped", e.messageId());
            return;
        }
        UUID householdId = RequestContext.householdId();
        Instant now = clock.instant();
        Map<UUID, MasteryChangeCause> touched = new LinkedHashMap<>();
        Map<UUID, UUID> causeEvidence = new HashMap<>();

        if (Objects.nonNull(e.supersedesEvaluationId()))
            for (CompetencyEvidence old :
                    evidence.findBySourceIdAndStatus(e.supersedesEvaluationId(), EvidenceStatus.ACTIVE)) {
                old.setStatus(EvidenceStatus.REVOKED);
                old.setRevokedAt(now);
                old.setRevokedReason("SUPERSEDED");
                old.setRevokedBySourceId(e.evaluationId());
                evidence.save(old);
                touched.put(old.getCompetencyId(), MasteryChangeCause.REVOCATION);
                log.info("Evidence {} revoked: evaluation {} superseded", old.getId(), e.supersedesEvaluationId());
            }

        EvidenceSource source = source(e.purpose());
        if (evidence.existsBySourceTypeAndSourceId(source, e.evaluationId()))
            log.info("Evidence of evaluation {} already stored", e.evaluationId());
        else
            for (EvidenceInput in : e.inputs()) {
                CompetencyEvidence row = evidence.save(CompetencyEvidence.builder()
                        .id(Ids.next())
                        .householdId(householdId)
                        .studentId(e.studentId())
                        .competencyId(in.competencyId())
                        .sourceType(source)
                        .sourceId(e.evaluationId())
                        .score(unit(in.score()))
                        .difficulty(Math.clamp(in.difficulty(), 1, 5))
                        .independence(unit(Objects.requireNonNullElse(in.independence(), BigDecimal.ONE)))
                        .exerciseType(in.exerciseType())
                        .demonstratesUnderstanding(Boolean.TRUE.equals(in.demonstratesUnderstanding()))
                        .weightOverride(source == EvidenceSource.SELF_REPORT ? BigDecimal.ZERO : null)
                        .observedAt(Objects.requireNonNullElse(e.observedAt(), now))
                        .inputsVersion(String.valueOf(e.inputsVersion()))
                        .status(EvidenceStatus.ACTIVE)
                        .createdAt(now)
                        .build());
                touched.put(in.competencyId(), MasteryChangeCause.EVIDENCE);
                causeEvidence.put(in.competencyId(), row.getId());
                log.info(
                        "Evidence {} appended: competency {}, {} score {}",
                        row.getId(),
                        in.competencyId(),
                        source,
                        row.getScore());
            }
        evidence.flush();

        Algorithm algorithm = active();
        Set<UUID> done = new LinkedHashSet<>();
        touched.forEach((competencyId, cause) -> {
            for (UUID member : competencies.findLineageIds(competencyId))
                if (done.add(member))
                    recompute(
                            householdId, e.studentId(), member, cause, causeEvidence.get(competencyId), now, algorithm);
        });
    }

    private static EvidenceSource source(String purpose) {
        return switch (Objects.requireNonNullElse(purpose, "TASK")) {
            case "EXAM" -> EvidenceSource.EXAM_EVALUATION;
            case "DIAGNOSTIC" -> EvidenceSource.DIAGNOSTIC;
            default -> EvidenceSource.TASK_EVALUATION;
        };
    }

    // ------------------------------------------------------------------ projection

    /** Recomputes one projection row; records history and publishes events when the level or the flag changes. */
    private void recompute(
            UUID householdId,
            UUID studentId,
            UUID competencyId,
            MasteryChangeCause cause,
            UUID causeEvidenceId,
            Instant now,
            Algorithm algorithm) {
        List<UUID> lineage = competencies.findLineageIds(competencyId);
        List<MasteryCalculator.Evidence> active =
                evidence.findByStudentIdAndCompetencyIdInOrderByObservedAtAsc(studentId, lineage).stream()
                        .filter(x -> x.getStatus() == EvidenceStatus.ACTIVE)
                        .map(KnowledgeServiceImpl::input)
                        .toList();
        MasteryCalculator.Result r = MasteryCalculator.calculate(active, now, algorithm.params());

        StudentCompetency row = projection
                .findByStudentIdAndCompetencyId(studentId, competencyId)
                .orElse(null);
        MasteryLevel from = Objects.isNull(row) ? MasteryLevel.NOT_ASSESSED : row.getLevel();
        boolean wasDecaying = Objects.nonNull(row) && row.isDecaying();
        boolean isNew = Objects.isNull(row);
        if (isNew)
            row = StudentCompetency.builder()
                    .studentId(studentId)
                    .competencyId(competencyId)
                    .householdId(householdId)
                    .build();
        row.setLevel(r.level());
        row.setDecaying(r.decaying());
        row.setMasteryScore(unit(r.masteryScore()));
        row.setConfidence(unit(r.confidence()));
        row.setRetention(unit(r.retention()));
        row.setHalfLifeDays(
                Objects.isNull(r.halfLifeDays())
                        ? null
                        : BigDecimal.valueOf(r.halfLifeDays()).setScale(2, RoundingMode.HALF_UP));
        row.setSuccessCount(r.successCount());
        row.setDistinctSuccessDays(r.distinctSuccessDays());
        row.setDistinctExerciseTypes(r.distinctExerciseTypes());
        row.setReasons(reasons(r.reasons()));
        row.setLastEvidenceAt(r.lastEvidenceAt());
        row.setLastAssessedAt(now);
        row.setNextReviewDue(r.nextReviewDue());
        row.setAlgorithmVersion(algorithm.version());
        row.setUpdatedAt(now);
        projection.save(row);

        boolean levelChanged = from != r.level();
        if (isNew || levelChanged || wasDecaying != r.decaying() || cause == MasteryChangeCause.REBUILD)
            history.save(StudentCompetencyHistory.builder()
                    .id(Ids.next())
                    .studentId(studentId)
                    .competencyId(competencyId)
                    .level(r.level())
                    .masteryScore(row.getMasteryScore())
                    .confidence(row.getConfidence())
                    .decaying(r.decaying())
                    .algorithmVersion(algorithm.version())
                    .cause(cause)
                    .causeEvidenceId(causeEvidenceId)
                    .recordedAt(now)
                    .build());
        if (!levelChanged && wasDecaying == r.decaying()) return;

        String subjectCode = subjectCode(competencyId);
        var change = new KnowledgeEventProducer.Change(
                studentId,
                competencyId,
                subjectCode,
                from.name(),
                r.level().name(),
                row.getMasteryScore(),
                row.getConfidence(),
                r.decaying(),
                algorithm.version());
        if (levelChanged) {
            events.masteryChanged(change);
            log.info("Mastery of competency {} changed {} → {} ({})", competencyId, from, r.level(), cause);
            if (r.level() == MasteryLevel.GAP)
                events.gapDetected(change, dependencies.findRequiredDependents(competencyId));
        }
        if (r.decaying() && !wasDecaying) {
            events.decaying(
                    studentId,
                    competencyId,
                    subjectCode,
                    row.getRetention(),
                    r.level().name());
            log.info("Competency {} is decaying (retention {})", competencyId, row.getRetention());
        }
    }

    private static MasteryCalculator.Evidence input(CompetencyEvidence x) {
        return new MasteryCalculator.Evidence(
                x.getSourceType(),
                x.getScore().doubleValue(),
                x.getDifficulty(),
                x.getIndependence().doubleValue(),
                x.getExerciseType(),
                x.isDemonstratesUnderstanding(),
                Objects.isNull(x.getWeightOverride())
                        ? null
                        : x.getWeightOverride().doubleValue(),
                x.getObservedAt());
    }

    private String subjectCode(UUID competencyId) {
        return competencies
                .findById(competencyId)
                .map(c -> c.getCurriculumSubject().getSubject().getCode())
                .orElse(null);
    }

    private static JsonNode reasons(List<MasteryCalculator.Reason> reasons) {
        ArrayNode a = JSON.createArrayNode();
        for (MasteryCalculator.Reason r : reasons)
            a.addObject()
                    .put("code", r.code())
                    .put("current", BigDecimal.valueOf(r.current()).setScale(3, RoundingMode.HALF_UP))
                    .put("needed", BigDecimal.valueOf(r.needed()).setScale(3, RoundingMode.HALF_UP));
        return a;
    }

    private static BigDecimal unit(Double v) {
        return Objects.isNull(v) ? null : unit(BigDecimal.valueOf(v));
    }

    private static BigDecimal unit(BigDecimal v) {
        if (Objects.isNull(v)) return null;
        return v.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(3, RoundingMode.HALF_UP);
    }

    private Algorithm active() {
        MasteryAlgorithm a =
                algorithms.findActive().orElseThrow(() -> new IllegalStateException("No ACTIVE mastery algorithm"));
        return new Algorithm(a.getVersion(), params(a.getParameters()));
    }

    static MasteryCalculator.Params params(JsonNode p) {
        Map<EvidenceSource, Double> sources = new EnumMap<>(EvidenceSource.class);
        p.get("sourceWeights")
                .properties()
                .forEach(f -> sources.put(
                        EvidenceSource.valueOf(f.getKey()), f.getValue().asDouble()));
        Map<Integer, Double> difficulty = new HashMap<>();
        p.get("difficultyWeights")
                .properties()
                .forEach(f -> difficulty.put(
                        Integer.parseInt(f.getKey()), f.getValue().asDouble()));
        return new MasteryCalculator.Params(
                Map.copyOf(sources),
                Map.copyOf(difficulty),
                p.get("halfLifeStartDays").asDouble(),
                p.get("halfLifeGrowth").asDouble(),
                p.get("halfLifeMaxDays").asDouble(),
                p.get("successQ").asDouble(),
                p.get("failureQ").asDouble(),
                p.get("confidenceDivisor").asDouble(),
                p.get("gapConfidence").asDouble(),
                p.get("gapScore").asDouble(),
                p.get("developingScore").asDouble(),
                p.get("developingConfidence").asDouble(),
                p.get("proficientScore").asDouble(),
                p.get("proficientConfidence").asDouble(),
                p.get("masteredScore").asDouble(),
                p.get("masteredConfidence").asDouble(),
                p.get("masteredMinSuccesses").asInt(),
                p.get("masteredMinSuccessDays").asInt(),
                p.get("masteredMinExerciseTypes").asInt(),
                p.get("examPassScore").asDouble(),
                p.get("decayRetention").asDouble(),
                p.get("zone").asString());
    }

    // ------------------------------------------------------------------ rebuild and decay

    @Override
    public int rebuild(UUID studentId) {
        Algorithm algorithm = active();
        Instant now = clock.instant();
        List<Object[]> pairs = evidence.findPairs(studentId);
        for (Object[] p : pairs)
            asSystem(
                    (UUID) p[0],
                    () -> tx.executeWithoutResult(s -> recompute(
                            (UUID) p[0], (UUID) p[1], (UUID) p[2], MasteryChangeCause.REBUILD, null, now, algorithm)));
        log.info("Mastery projection rebuilt with {}: {} row(s)", algorithm.version(), pairs.size());
        return pairs.size();
    }

    /** A new ACTIVE algorithm version rebuilds the projection at startup (K4). */
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildIfOutdated() {
        String version =
                algorithms.findActive().map(MasteryAlgorithm::getVersion).orElse(null);
        if (Objects.isNull(version) || projection.countOutdated(version) == 0) return;
        log.info("Mastery algorithm {} is new: rebuilding the projection", version);
        rebuild(null);
    }

    @Override
    public int decay() {
        Algorithm algorithm = active();
        Instant now = clock.instant();
        List<StudentCompetency> held = projection.findByLevelIn(HELD);
        for (StudentCompetency s : held)
            asSystem(
                    s.getHouseholdId(),
                    () -> tx.executeWithoutResult(t -> recompute(
                            s.getHouseholdId(),
                            s.getStudentId(),
                            s.getCompetencyId(),
                            MasteryChangeCause.DECAY_JOB,
                            null,
                            now,
                            algorithm)));
        return held.size();
    }

    private static void asSystem(UUID householdId, Runnable body) {
        RequestContext.runAs(new RequestContext.Context(Actor.system("knowledge"), householdId, Ids.next()), body);
    }

    // ------------------------------------------------------------------ reads

    @Override
    @Transactional(readOnly = true)
    public KnowledgeMapResponse parentMap(UUID studentId, UUID subjectId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        return map(householdId, studentId, subjectId);
    }

    @Override
    @Transactional(readOnly = true)
    public CompetencyMasteryResponse parentCompetency(UUID studentId, UUID competencyId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        return mastery(householdId, studentId, competencyId);
    }

    @Override
    @Transactional(readOnly = true)
    public ua.uateacher.contract.student.model.KnowledgeMapResponse studentMap(UUID subjectId) {
        return mapper.toStudent(
                map(RequestContext.householdId(), RequestContext.actor().uuid(), subjectId));
    }

    @Override
    @Transactional(readOnly = true)
    public ua.uateacher.contract.student.model.CompetencyMasteryResponse studentCompetency(UUID competencyId) {
        return mapper.toStudent(
                mastery(RequestContext.householdId(), RequestContext.actor().uuid(), competencyId));
    }

    private KnowledgeMapResponse map(UUID householdId, UUID studentId, UUID subjectId) {
        String version =
                algorithms.findActive().map(MasteryAlgorithm::getVersion).orElse(null);
        return mapper.map(version, maps.findMap(householdId, studentId, subjectId));
    }

    private CompetencyMasteryResponse mastery(UUID householdId, UUID studentId, UUID competencyId) {
        Competency c = competencies.visible(householdId, List.of(competencyId)).stream()
                .findFirst()
                .orElseThrow(() -> notFound("Competency"));
        List<CompetencyEvidence> rows = new ArrayList<>(evidence.findByStudentIdAndCompetencyIdInOrderByObservedAtAsc(
                studentId, competencies.findLineageIds(competencyId)));
        rows.sort(Comparator.comparing(CompetencyEvidence::getObservedAt).reversed());
        return mapper.mastery(
                c,
                projection
                        .findByStudentIdAndCompetencyId(studentId, competencyId)
                        .orElse(null),
                rows,
                history.findByStudentIdAndCompetencyIdOrderByRecordedAtAsc(studentId, competencyId));
    }
}
