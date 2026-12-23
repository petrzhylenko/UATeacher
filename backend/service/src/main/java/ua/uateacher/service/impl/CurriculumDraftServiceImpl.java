package ua.uateacher.service.impl;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.CurriculumKind;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.domain.DependencyOrigin;
import ua.uateacher.common.domain.NodeType;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;
import ua.uateacher.persistence.jpa.entity.Curriculum;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumVersionRepository;
import ua.uateacher.service.CurriculumDraftService;
import ua.uateacher.service.model.ApplyCompetency;
import ua.uateacher.service.model.DraftTarget;
import ua.uateacher.service.model.EnsureProgramDraft;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurriculumDraftServiceImpl implements CurriculumDraftService {
    private static final String NO_SECTION = "Без розділу";

    private final CurriculumRepository curricula;
    private final CurriculumVersionRepository versions;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final CurriculumNodeRepository nodes;
    private final CurriculumSupport support;
    private final CompetencyDependencyRepository dependencies;

    @Override
    @Transactional
    public DraftTarget ensureProgramDraft(EnsureProgramDraft c) {
        UUID h = RequestContext.householdId();
        var existing = versions.findDraftFromDocument(c.documentVersionId(), h);
        if (existing.isPresent()) {
            CurriculumVersion v = existing.get();
            CurriculumSubject cs = curriculumSubjects.findByCurriculumVersionId(v.getId()).stream()
                    .filter(s -> s.getSubjectId().equals(c.subjectId()))
                    .findFirst()
                    .orElseGet(() -> support.insertSubject(v.getId(), c.subjectId(), c.gradeFrom(), c.gradeTo()));
            log.info("Reusing DRAFT curriculum version {} for document version {}", v.getId(), c.documentVersionId());
            return new DraftTarget(v.getCurriculumId(), v.getId(), cs.getId());
        }
        Curriculum curriculum = curricula.insert(Curriculum.builder()
                .id(Ids.next())
                .householdId(h)
                .name(c.title())
                .kind(CurriculumKind.MODEL_PROGRAM)
                .build());
        CurriculumVersion version = versions.save(CurriculumVersion.builder()
                .id(Ids.next())
                .curriculumId(curriculum.getId())
                .editionLabel("з документа " + c.documentVersionId().toString().substring(0, 8))
                .status(CurriculumVersionStatus.DRAFT)
                .sourceDocumentVersionId(c.documentVersionId())
                .build());
        CurriculumSubject cs = support.insertSubject(version.getId(), c.subjectId(), c.gradeFrom(), c.gradeTo());
        log.info(
                "Created curriculum {} with DRAFT version {} for document version {}",
                curriculum.getId(),
                version.getId(),
                c.documentVersionId());
        return new DraftTarget(curriculum.getId(), version.getId(), cs.getId());
    }

    @Override
    @Transactional
    public UUID applyCompetency(ApplyCompetency c) {
        CurriculumSubject cs = support.requireDraftSubject(c.curriculumSubjectId());
        UUID nodeId = ensurePath(cs.getId(), c.nodePath(), c.sourcePage());
        String code = support.uniqueCode(cs, c.code(), c.grade());
        Competency created = support.insertCompetency(Competency.builder()
                .curriculumSubjectId(cs.getId())
                .nodeId(nodeId)
                .code(code)
                .statement(c.statement())
                .grade(c.grade())
                .sourceDocumentVersionId(c.sourceDocumentVersionId())
                .sourcePage(c.sourcePage())
                .sourceQuote(c.sourceQuote())
                .createdFromProposalId(c.proposalId()));
        log.debug("Applied proposal {} as competency {} ({})", c.proposalId(), created.getId(), code);
        return created.getId();
    }

    @Override
    @Transactional
    public UUID applyDependency(UUID competencyId, UUID prerequisiteId, String strength) {
        dependencies.lockGraph();
        Map<UUID, Set<UUID>> graph = new HashMap<>();
        for (CompetencyDependency d : dependencies.liveEdges())
            graph.computeIfAbsent(d.getCompetencyId(), k -> new HashSet<>()).add(d.getPrerequisiteId());
        if (graph.getOrDefault(competencyId, Set.of()).contains(prerequisiteId)
                || reaches(graph, prerequisiteId, competencyId)) {
            log.debug("Dependency {} requires {} skipped: present or cyclic", competencyId, prerequisiteId);
            return null;
        }
        CompetencyDependency d = dependencies.insert(CompetencyDependency.builder()
                .id(Ids.next())
                .competencyId(competencyId)
                .prerequisiteId(prerequisiteId)
                .strength(strength)
                .origin(DependencyOrigin.AI_PROPOSED_APPROVED)
                .approvedByParentId(RequestContext.actor().uuid())
                .build());
        return d.getId();
    }

    private static boolean reaches(Map<UUID, Set<UUID>> graph, UUID from, UUID to) {
        Deque<UUID> stack = new ArrayDeque<>(List.of(from));
        Set<UUID> seen = new HashSet<>();
        while (!stack.isEmpty()) {
            UUID n = stack.pop();
            if (n.equals(to)) return true;
            if (seen.add(n)) stack.addAll(graph.getOrDefault(n, Set.of()));
        }
        return false;
    }

    /** Finds or creates the nodes of the path; returns the deepest one. */
    private UUID ensurePath(UUID curriculumSubjectId, List<String> nodePath, int sourcePage) {
        List<String> path = Objects.isNull(nodePath) || nodePath.isEmpty() ? List.of(NO_SECTION) : nodePath;
        UUID parent = null;
        for (int depth = 0; depth < path.size(); depth++) {
            String title = path.get(depth).strip();
            if (title.isEmpty()) continue;
            UUID p = parent;
            NodeType type = NodeType.forDepth(depth, path.size());
            parent = nodes.findSibling(curriculumSubjectId, p, title)
                    .map(CurriculumNode::getId)
                    .orElseGet(() -> support.insertNode(curriculumSubjectId, p, type, title, sourcePage));
        }
        if (Objects.isNull(parent))
            parent = support.insertNode(curriculumSubjectId, null, NodeType.TOPIC, NO_SECTION, sourcePage);
        return parent;
    }
}
