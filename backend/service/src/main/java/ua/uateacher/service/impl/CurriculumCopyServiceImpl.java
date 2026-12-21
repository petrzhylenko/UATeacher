package ua.uateacher.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.service.CurriculumCopyService;

/**
 * Deep copy with new ids. Competencies keep their {@code lineageKey}, so progress and materials linked to a
 * competency follow it into the new edition; node paths and ordinals are kept as they are.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CurriculumCopyServiceImpl implements CurriculumCopyService {
    private final CurriculumSubjectRepository curriculumSubjects;
    private final CurriculumNodeRepository nodes;
    private final CompetencyRepository competencies;
    private final CompetencyDependencyRepository dependencies;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int copyContent(UUID sourceVersionId, UUID targetVersionId) {
        Map<UUID, UUID> competencyIds = new HashMap<>();
        for (CurriculumSubject cs : curriculumSubjects.findByCurriculumVersionId(sourceVersionId)) {
            UUID newSubjectId = curriculumSubjects
                    .insert(CurriculumSubject.builder()
                            .id(Ids.next())
                            .curriculumVersionId(targetVersionId)
                            .subjectId(cs.getSubjectId())
                            .gradeFrom(cs.getGradeFrom())
                            .gradeTo(cs.getGradeTo())
                            .build())
                    .getId();
            Map<UUID, UUID> nodeIds = copyNodes(cs.getId(), newSubjectId);
            for (Competency c : competencies.findByCurriculumSubjectIdOrderByCode(cs.getId())) {
                UUID id = Ids.next();
                competencies.insert(Competency.builder()
                        .id(id)
                        .curriculumSubjectId(newSubjectId)
                        .nodeId(nodeIds.get(c.getNodeId()))
                        .code(c.getCode())
                        .statement(c.getStatement())
                        .expectedOutcomes(c.getExpectedOutcomes())
                        .grade(c.getGrade())
                        .lineageKey(c.getLineageKey())
                        .sourceDocumentVersionId(c.getSourceDocumentVersionId())
                        .sourcePage(c.getSourcePage())
                        .sourceQuote(c.getSourceQuote())
                        .status(CurriculumVersionStatus.DRAFT)
                        .createdFromProposalId(c.getCreatedFromProposalId())
                        .build());
                competencyIds.put(c.getId(), id);
            }
        }
        int edges = copyDependencies(sourceVersionId, competencyIds);
        log.info(
                "Copied {} competencies and {} dependencies from version {} into {}",
                competencyIds.size(),
                edges,
                sourceVersionId,
                targetVersionId);
        return competencyIds.size();
    }

    /** Parents before children: ordered by materialized path. */
    private Map<UUID, UUID> copyNodes(UUID sourceSubjectId, UUID targetSubjectId) {
        Map<UUID, UUID> ids = new HashMap<>();
        for (CurriculumNode n : nodes.findByCurriculumSubjectIdOrderByPath(sourceSubjectId)) {
            UUID id = Ids.next();
            nodes.insert(CurriculumNode.builder()
                    .id(id)
                    .curriculumSubjectId(targetSubjectId)
                    .parentId(ids.get(n.getParentId()))
                    .nodeType(n.getNodeType())
                    .title(n.getTitle())
                    .ordinal(n.getOrdinal())
                    .grade(n.getGrade())
                    .path(n.getPath())
                    .sourceRef(n.getSourceRef())
                    .build());
            ids.put(n.getId(), id);
        }
        return ids;
    }

    private int copyDependencies(UUID sourceVersionId, Map<UUID, UUID> competencyIds) {
        List<CompetencyDependency> edges = dependencies.ofVersion(sourceVersionId);
        for (CompetencyDependency d : edges) {
            dependencies.insert(CompetencyDependency.builder()
                    .id(Ids.next())
                    .competencyId(competencyIds.get(d.getCompetencyId()))
                    .prerequisiteId(competencyIds.get(d.getPrerequisiteId()))
                    .strength(d.getStrength())
                    .origin(d.getOrigin())
                    .approvedByParentId(d.getApprovedByParentId())
                    .build());
        }
        return edges.size();
    }
}
