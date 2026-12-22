package ua.uateacher.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.service.GatingService;
import ua.uateacher.service.RemediationService;
import ua.uateacher.service.TaskGenerationService;

/**
 * W3 first cut (D-111). Targets: the task's unmet REQUIRED prerequisites, weakest first; when every prerequisite is met,
 * the task's own competencies below PROFICIENT (primary first); when even those are met, all of them, so the block
 * still lifts on the next mastery change. At most {@link #MAX_TARGETS}. A target without an ACTIVE lesson in the
 * task's subject gets no remedial task (a lower-grade prerequisite has none yet) and waits for evidence from
 * elsewhere, e.g. the planner's gap supply or the diagnostic.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RemediationServiceImpl implements RemediationService {
    static final int MAX_TARGETS = 3;

    private final GatingService gating;
    private final TaskGenerationService generation;
    private final LearningMaterialRepository materials;
    private final EnrollmentRepository enrollments;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> onRemediationBlock(LearningTask task) {
        List<UUID> own = task.getCompetencies().stream()
                .sorted(Comparator.comparing(TaskCompetencyRef::isPrimary).reversed())
                .map(TaskCompetencyRef::getCompetencyId)
                .toList();
        List<UUID> targets = targets(task.getStudentId(), own);
        task.setRemediationCompetencyIds(targets.toArray(UUID[]::new));
        UUID subjectId =
                enrollments.findById(task.getEnrollmentId()).orElseThrow().getSubjectId();
        int requested = 0;
        for (UUID competencyId : targets) {
            List<LearningMaterial> lessons = materials.lessonsFor(task.getHouseholdId(), subjectId, competencyId);
            if (lessons.isEmpty()) {
                log.info("Task {}: no lesson for remediated competency {}", task.getId(), competencyId);
                continue;
            }
            generation.requestRemedial(task, lessons.getFirst().getId());
            requested++;
        }
        if (requested == 0 && !targets.isEmpty())
            log.warn("Task {} blocked for remediation without any remedial task: no lessons", task.getId());
        log.info(
                "Task {} blocked for remediation: {} competenc(ies), {} remedial request(s)",
                task.getId(),
                targets.size(),
                requested);
        return targets;
    }

    private List<UUID> targets(UUID studentId, List<UUID> own) {
        Map<UUID, MasteryLevel> prerequisites = new LinkedHashMap<>();
        for (GatingService.Unmet u : gating.check(studentId, own).unmet())
            prerequisites.putIfAbsent(u.prerequisiteId(), u.level());
        if (!prerequisites.isEmpty())
            return prerequisites.entrySet().stream()
                    .sorted(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .limit(MAX_TARGETS)
                    .toList();
        List<UUID> weak = new ArrayList<>();
        for (UUID c : own) if (!GatingService.met(gating.level(studentId, c))) weak.add(c);
        return (weak.isEmpty() ? own : weak).stream().limit(MAX_TARGETS).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean remediated(LearningTask task) {
        List<UUID> targets = Arrays.asList(task.getRemediationCompetencyIds());
        if (targets.isEmpty()) // blocked before remediation targets were stored
        targets = task.getCompetencies().stream()
                .map(TaskCompetencyRef::getCompetencyId)
                .toList();
        return targets.stream().allMatch(c -> GatingService.met(gating.level(task.getStudentId(), c)));
    }
}
