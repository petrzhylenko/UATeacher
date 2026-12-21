package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.exception;
import static ua.uateacher.common.exception.ExceptionUtils.stale;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;
import static ua.uateacher.common.exception.ExceptionUtils.throwIfViolations;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.domain.DependencyGraph;
import ua.uateacher.common.domain.NodeType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.persistence.jpa.entity.Curriculum;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;

/** Rules of curriculum editing (C3, C4, S-03.1, S-03.2). */
@Component
@RequiredArgsConstructor
public class CurriculumValidator {
    private final CurriculumNodeRepository nodes;
    private final CompetencyRepository competencies;
    private final CompetencyDependencyRepository dependencies;

    /** Only the household's own DRAFT versions can change (C3). */
    public void requireEditable(Curriculum curriculum, CurriculumVersion version) {
        requireOwned(curriculum);
        throwIf(version.getStatus() != CurriculumVersionStatus.DRAFT, ErrorCode.CURRICULUM_VERSION_IMMUTABLE);
    }

    /** Same rule as {@link #requireEditable}, for the UI's {@code editable} flag. */
    public boolean isEditable(Curriculum curriculum, CurriculumVersion version) {
        return Objects.nonNull(curriculum.getHouseholdId()) && version.getStatus() == CurriculumVersionStatus.DRAFT;
    }

    /** Shared catalog curricula (no household) are read-only for every household. */
    public void requireOwned(Curriculum curriculum) {
        throwIf(Objects.isNull(curriculum.getHouseholdId()), ErrorCode.SHARED_CURRICULUM_READ_ONLY);
    }

    public void requireVersion(CurriculumVersion version, int expectedVersion) {
        if (version.getVersion() != expectedVersion) throw stale();
    }

    public void requireGradeRange(int from, int to) {
        if (from > to)
            throw exception(ErrorCode.INVALID_GRADES, List.of(new FieldViolation("gradeTo", "RANGE")), from, to);
    }

    public void requireGradeWithin(int grade, CurriculumSubject cs) {
        if (grade < cs.getGradeFrom() || grade > cs.getGradeTo())
            throw exception(
                    ErrorCode.GRADE_OUT_OF_RANGE,
                    List.of(new FieldViolation(
                            "grade", "RANGE", Map.of("min", cs.getGradeFrom(), "max", cs.getGradeTo()))),
                    grade,
                    cs.getGradeFrom(),
                    cs.getGradeTo());
    }

    public void requireCanContain(CurriculumNode parent, NodeType child) {
        if (!parent.getNodeType().canContain(child))
            throw exception(
                    ErrorCode.NODE_LEVEL_ORDER,
                    List.of(new FieldViolation("nodeType", "LEVEL")),
                    parent.getNodeType(),
                    child);
    }

    public void requireUniqueNode(UUID curriculumSubjectId, UUID parentId, String title) {
        throwIf(nodes.findSibling(curriculumSubjectId, parentId, title).isPresent(), ErrorCode.NODE_EXISTS);
    }

    public void requireEmptyNode(UUID nodeId) {
        throwIf(
                nodes.existsByParentId(nodeId) || competencies.existsByNodeId(nodeId),
                ErrorCode.NODE_NOT_EMPTY,
                nodeId);
    }

    public void requireUniqueCode(UUID curriculumSubjectId, String code) {
        throwIf(
                competencies.existsByCurriculumSubjectIdAndCode(curriculumSubjectId, code),
                ErrorCode.COMPETENCY_CODE_EXISTS,
                code);
    }

    /** Every subject of the version needs at least one competency. */
    public void requireActivatable(List<CurriculumSubject> subjects, Map<UUID, String> subjectCodes) {
        List<FieldViolation> problems = new ArrayList<>();
        if (subjects.isEmpty()) problems.add(new FieldViolation("subjects", "EMPTY"));
        for (CurriculumSubject s : subjects) {
            if (competencies.countByCurriculumSubjectId(s.getId()) == 0)
                problems.add(new FieldViolation("subjects[" + subjectCodes.get(s.getId()) + "]", "NO_COMPETENCIES"));
        }
        throwIfViolations(problems, ErrorCode.VERSION_NOT_VALID);
    }

    /** A new prerequisite edge must be new and keep the graph acyclic (C4). Call under the graph lock. */
    public void requireAcyclicNewEdge(UUID competencyId, UUID prerequisiteId, Map<UUID, Set<UUID>> liveGraph) {
        throwIf(
                dependencies.existsByCompetencyIdAndPrerequisiteId(competencyId, prerequisiteId),
                ErrorCode.DEPENDENCY_EXISTS);
        throwIf(DependencyGraph.createsCycle(liveGraph, competencyId, prerequisiteId), ErrorCode.DAG_CYCLE);
    }
}
