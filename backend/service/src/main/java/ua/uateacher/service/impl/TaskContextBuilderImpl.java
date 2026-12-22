package ua.uateacher.service.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.TaskContextBuilder;
import ua.uateacher.service.model.CompetencyView;
import ua.uateacher.service.model.TaskContextPack;

/**
 * The lesson and its child materials (theory, exercises, texts) as validated by the parent's review, plus the
 * competencies they teach that belong to the enrollment's curriculum (CT4). Pending enrollments have no
 * curriculum, so their packs carry no competencies.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(propagation = Propagation.MANDATORY)
public class TaskContextBuilderImpl implements TaskContextBuilder {
    static final int MAX_MATERIAL_CHARS = 12_000;
    static final int MAX_TOTAL_CHARS = 30_000;

    private final LearningMaterialRepository materials;
    private final SubjectRepository subjects;
    private final CompetencyQueryService competencies;

    @Override
    public TaskContextPack build(Enrollment enrollment, LearningMaterial lesson, int difficulty) {
        var subject = subjects.findById(enrollment.getSubjectId()).orElseThrow();
        List<LearningMaterial> children = materials.findByParentMaterialIdOrderByOrdinal(lesson.getId());

        int budget = MAX_TOTAL_CHARS;
        TaskContextPack.Material lessonPart = part(lesson, Math.min(budget, MAX_MATERIAL_CHARS));
        budget -= lessonPart.text().length();
        List<TaskContextPack.Material> childParts = new ArrayList<>();
        for (LearningMaterial c : children) {
            if (budget <= 200) break;
            TaskContextPack.Material p = part(c, Math.min(budget, MAX_MATERIAL_CHARS));
            childParts.add(p);
            budget -= p.text().length();
        }

        Set<UUID> linked = new LinkedHashSet<>();
        lesson.getCompetencies().stream().map(Competency::getId).forEach(linked::add);
        children.forEach(
                c -> c.getCompetencies().stream().map(Competency::getId).forEach(linked::add));
        List<CompetencyView> enrolled = competencies.byIds(linked).values().stream()
                .filter(c -> Objects.nonNull(enrollment.getCurriculumSubjectId())
                        && enrollment.getCurriculumSubjectId().equals(c.curriculumSubjectId()))
                .filter(c -> "ACTIVE".equals(c.status()))
                .sorted(Comparator.comparing(CompetencyView::code))
                .toList();
        Map<String, CompetencyView> refs = new LinkedHashMap<>();
        for (int i = 0; i < enrolled.size(); i++) refs.put("C" + (i + 1), enrolled.get(i));

        log.debug(
                "Context pack for lesson {}: {} child material(s) of {}, {} of {} linked competencies enrolled",
                lesson.getId(),
                childParts.size(),
                children.size(),
                refs.size(),
                linked.size());
        return new TaskContextPack(
                subject.getId(),
                subject.getCode(),
                subject.getNameUk(),
                Objects.requireNonNullElse(lesson.getGrade(), enrollment.getGrade()),
                difficulty,
                lessonPart,
                childParts,
                refs);
    }

    private static TaskContextPack.Material part(LearningMaterial m, int maxChars) {
        String text = Objects.requireNonNullElse(m.getTextContent(), "");
        if (text.length() > maxChars) text = text.substring(0, maxChars) + "\n[…]";
        return new TaskContextPack.Material(m.getId(), m.getKind().name(), m.getLabel(), m.getTitle(), text);
    }
}
