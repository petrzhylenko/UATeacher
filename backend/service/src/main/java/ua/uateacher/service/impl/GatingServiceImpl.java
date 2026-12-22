package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.GatingCheckResponse;
import ua.uateacher.contract.model.GatingOverrideRequest;
import ua.uateacher.contract.model.GatingOverrideResponse;
import ua.uateacher.contract.model.UnmetPrerequisite;
import ua.uateacher.messaging.producer.KnowledgeEventProducer;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;
import ua.uateacher.persistence.jpa.entity.GatingOverride;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.StudentCompetency;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.GatingOverrideRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.StudentCompetencyRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.GatingService;
import ua.uateacher.service.validation.GatingOverrideValidator;

@Service
@RequiredArgsConstructor
@Slf4j
public class GatingServiceImpl implements GatingService {
    private static final Set<MasteryLevel> MET = Set.of(MasteryLevel.PROFICIENT, MasteryLevel.MASTERED);

    private final CompetencyDependencyRepository dependencies;
    private final CompetencyRepository competencies;
    private final StudentCompetencyRepository projection;
    private final GatingOverrideRepository overrides;
    private final StudentRepository students;
    private final LearningTaskRepository tasks;
    private final GatingOverrideValidator validator;
    private final KnowledgeEventProducer events;
    private final AuditService audit;
    private final Clock clock;

    // ------------------------------------------------------------------ the rule

    @Override
    @Transactional(readOnly = true)
    public Check check(UUID studentId, Collection<UUID> competencyIds) {
        if (competencyIds.isEmpty()) return new Check(true, List.of());
        Instant now = clock.instant();
        Set<UUID> overridden = overrides.findByStudentIdAndRevokedAtIsNull(studentId).stream()
                .filter(o -> o.activeAt(now))
                .map(GatingOverride::getCompetencyId)
                .collect(Collectors.toSet());
        List<Unmet> unmet = new ArrayList<>();
        Map<UUID, MasteryLevel> levels = new HashMap<>();
        for (CompetencyDependency d : dependencies.findRequiredOf(competencyIds)) {
            if (overridden.contains(d.getCompetencyId())) continue;
            MasteryLevel level = levels.computeIfAbsent(d.getPrerequisiteId(), p -> bestLevel(studentId, p));
            if (!MET.contains(level)) unmet.add(new Unmet(d.getCompetencyId(), d.getPrerequisiteId(), level));
        }
        return new Check(unmet.isEmpty(), List.copyOf(unmet));
    }

    @Override
    @Transactional(readOnly = true)
    public MasteryLevel level(UUID studentId, UUID competencyId) {
        return bestLevel(studentId, competencyId);
    }

    /** The highest level among the prerequisite and its EQUIVALENT lineage (progress carries over editions). */
    private MasteryLevel bestLevel(UUID studentId, UUID competencyId) {
        return projection
                .findByStudentIdAndCompetencyIdIn(studentId, competencies.findLineageIds(competencyId))
                .stream()
                .map(StudentCompetency::getLevel)
                .max(Comparator.naturalOrder())
                .orElse(MasteryLevel.NOT_ASSESSED);
    }

    @Override
    public void reportGaps(UUID studentId, List<Unmet> unmet) {
        Map<UUID, List<UUID>> dependents = new HashMap<>();
        Map<UUID, MasteryLevel> level = new HashMap<>();
        for (Unmet u : unmet) {
            dependents
                    .computeIfAbsent(u.prerequisiteId(), k -> new ArrayList<>())
                    .add(u.competencyId());
            level.put(u.prerequisiteId(), u.level());
        }
        dependents.forEach((prerequisite, of) -> {
            StudentCompetency row = projection
                    .findByStudentIdAndCompetencyId(studentId, prerequisite)
                    .orElse(null);
            events.gapDetected(
                    new KnowledgeEventProducer.Change(
                            studentId,
                            prerequisite,
                            competencies
                                    .findById(prerequisite)
                                    .map(c -> c.getCurriculumSubject()
                                            .getSubject()
                                            .getCode())
                                    .orElse(null),
                            level.get(prerequisite).name(),
                            level.get(prerequisite).name(),
                            Objects.isNull(row) ? null : row.getMasteryScore(),
                            Objects.isNull(row) ? null : row.getConfidence(),
                            Objects.nonNull(row) && row.isDecaying(),
                            Objects.isNull(row) ? null : row.getAlgorithmVersion()),
                    of);
            log.info("Gap reported: prerequisite {} ({}) of {}", prerequisite, level.get(prerequisite), of);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public GatingCheckResponse taskGating(UUID taskId) {
        LearningTask t = tasks.findByIdAndHouseholdId(taskId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Task"));
        List<UUID> ids = t.getCompetencies().stream()
                .map(TaskCompetencyRef::getCompetencyId)
                .toList();
        Check c = check(t.getStudentId(), ids);
        Set<UUID> all = new HashSet<>(ids);
        c.unmet().forEach(u -> all.add(u.prerequisiteId()));
        Map<UUID, Competency> byId = competencies.findAllById(all).stream()
                .collect(Collectors.toMap(Competency::getId, Function.identity()));
        return new GatingCheckResponse(
                t.getStudentId(),
                c.canStart(),
                c.unmet().stream()
                        .map(u -> new UnmetPrerequisite(
                                u.competencyId(),
                                byId.get(u.competencyId()).getCode(),
                                u.prerequisiteId(),
                                byId.get(u.prerequisiteId()).getCode(),
                                byId.get(u.prerequisiteId()).getStatement(),
                                u.level()))
                        .toList());
    }

    // ------------------------------------------------------------------ overrides

    @Override
    @Transactional(readOnly = true)
    public List<GatingOverrideResponse> overrides(UUID studentId) {
        requireStudent(studentId);
        Instant now = clock.instant();
        return overrides.findByStudentIdOrderByValidFromDesc(studentId).stream()
                .map(o -> response(o, o.getCompetency(), now))
                .toList();
    }

    @Override
    @Transactional
    public GatingOverrideResponse create(UUID studentId, GatingOverrideRequest r) {
        UUID householdId = RequestContext.householdId();
        requireStudent(studentId);
        Instant now = clock.instant();
        validator.validate(r, now);
        Competency competency = competencies.visible(householdId, List.of(r.competencyId())).stream()
                .findFirst()
                .orElseThrow(() -> notFound("Competency"));
        throwIf(
                overrides.existsByStudentIdAndCompetencyIdAndRevokedAtIsNull(studentId, r.competencyId()),
                ErrorCode.GATING_OVERRIDE_EXISTS);
        UUID parentId = RequestContext.actor().uuid();
        GatingOverride o = overrides.saveAndFlush(GatingOverride.builder()
                .id(Ids.next())
                .householdId(householdId)
                .studentId(studentId)
                .competencyId(r.competencyId())
                .grantedByParentId(parentId)
                .reason(r.reason().strip())
                .validFrom(now)
                .validTo(r.validTo())
                .createdFromParentCommandId(RequestContext.correlationId())
                .build());
        events.overrideCreated(o.getId(), studentId, r.competencyId(), parentId);
        // the reason is the parent's own words: kept in the override, not copied into the audit log
        audit.record(AuditEntry.of(
                "GATING_OVERRIDE_CREATED",
                "GatingOverride",
                o.getId(),
                Map.of(
                        "studentId",
                        studentId.toString(),
                        "competencyId",
                        r.competencyId().toString())));
        log.info("Gating override {} created for competency {}", o.getId(), r.competencyId());
        return response(o, competency, now);
    }

    @Override
    @Transactional
    public GatingOverrideResponse revoke(UUID overrideId) {
        GatingOverride o = overrides
                .findByIdAndHouseholdId(overrideId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Gating override"));
        throwIf(Objects.nonNull(o.getRevokedAt()), ErrorCode.GATING_OVERRIDE_REVOKED);
        Instant now = clock.instant();
        o.setRevokedAt(now);
        o.setRevokedByParentId(RequestContext.actor().uuid());
        overrides.saveAndFlush(o);
        audit.record(AuditEntry.of(
                "GATING_OVERRIDE_REVOKED",
                "GatingOverride",
                o.getId(),
                Map.of(
                        "studentId",
                        o.getStudentId().toString(),
                        "competencyId",
                        o.getCompetencyId().toString())));
        log.info("Gating override {} revoked", o.getId());
        return response(o, o.getCompetency(), now);
    }

    private void requireStudent(UUID studentId) {
        students.findByIdAndHouseholdId(studentId, RequestContext.householdId()).orElseThrow(() -> notFound("Student"));
    }

    private static GatingOverrideResponse response(GatingOverride o, Competency c, Instant now) {
        return new GatingOverrideResponse(
                o.getId(),
                o.getStudentId(),
                o.getCompetencyId(),
                c.getCode(),
                c.getStatement(),
                o.getReason(),
                o.getValidFrom(),
                o.getValidTo(),
                o.getRevokedAt(),
                o.activeAt(now));
    }
}
