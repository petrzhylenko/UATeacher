package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.node.JsonNodeFactory;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.domain.NodeType;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;
import ua.uateacher.persistence.jpa.entity.Subject;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumVersionRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.service.validation.CurriculumValidator;

/** Loading with household checks, the DRAFT-only rule (C3) and inserts shared by the curriculum services. */
@Component
@RequiredArgsConstructor
@Slf4j
class CurriculumSupport {
    private final CurriculumRepository curricula;
    private final CurriculumVersionRepository versions;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final CurriculumNodeRepository nodes;
    private final CompetencyRepository competencies;
    private final SubjectRepository subjects;
    private final CurriculumValidator validator;

    OwnedVersion loadVersion(UUID versionId) {
        CurriculumVersion v = versions.findById(versionId).orElseThrow(() -> notFound("CurriculumVersion"));
        return curricula
                .findVisible(v.getCurriculumId(), RequestContext.householdId())
                .map(c -> new OwnedVersion(v, c))
                .orElseThrow(() -> notFound("CurriculumVersion"));
    }

    OwnedVersion requireDraft(UUID versionId) {
        OwnedVersion v = loadVersion(versionId);
        validator.requireEditable(v.curriculum(), v.version());
        return v;
    }

    CurriculumSubject requireDraftSubject(UUID curriculumSubjectId) {
        CurriculumSubject cs =
                curriculumSubjects.findById(curriculumSubjectId).orElseThrow(() -> notFound("CurriculumSubject"));
        requireDraft(cs.getCurriculumVersionId());
        return cs;
    }

    Competency visibleCompetency(UUID id) {
        return competencies.visible(RequestContext.householdId(), List.of(id)).stream()
                .findFirst()
                .orElseThrow(() -> notFound("Competency"));
    }

    CurriculumSubject insertSubject(UUID versionId, UUID subjectId, int gradeFrom, int gradeTo) {
        return curriculumSubjects.insert(CurriculumSubject.builder()
                .id(Ids.next())
                .curriculumVersionId(versionId)
                .subjectId(subjectId)
                .gradeFrom(gradeFrom)
                .gradeTo(gradeTo)
                .build());
    }

    UUID insertNode(UUID curriculumSubjectId, UUID parentId, NodeType type, String title, Integer sourcePage) {
        String parentPath = Objects.isNull(parentId)
                ? ""
                : nodes.findById(parentId).orElseThrow().getPath() + ".";
        int ordinal = nodes.nextOrdinal(curriculumSubjectId, parentId);
        return nodes.insert(CurriculumNode.builder()
                        .id(Ids.next())
                        .curriculumSubjectId(curriculumSubjectId)
                        .parentId(parentId)
                        .nodeType(type)
                        .title(title)
                        .ordinal(ordinal)
                        .path(parentPath + "%04d".formatted(ordinal))
                        .sourceRef(
                                Objects.isNull(sourcePage)
                                        ? null
                                        : JsonNodeFactory.instance.objectNode().put("page", sourcePage))
                        .build())
                .getId();
    }

    /**
     * Sets the node's ordinal and rewrites the materialized path of the node and its subtree, which orders the
     * tree (paths are {@code <parent path>.<ordinal as %04d>}).
     */
    void reposition(CurriculumNode node, int ordinal) {
        rewrite(node, ordinal, subtree(node));
    }

    /** Swaps two siblings; both subtrees are collected before either path changes. */
    void swap(CurriculumNode a, CurriculumNode b) {
        List<CurriculumNode> subtreeA = subtree(a);
        List<CurriculumNode> subtreeB = subtree(b);
        int ordinalA = a.getOrdinal();
        rewrite(a, b.getOrdinal(), subtreeA);
        rewrite(b, ordinalA, subtreeB);
    }

    private List<CurriculumNode> subtree(CurriculumNode node) {
        String prefix = node.getPath() + ".";
        return nodes.findByCurriculumSubjectIdOrderByPath(node.getCurriculumSubjectId()).stream()
                .filter(x -> x.getPath().startsWith(prefix))
                .toList();
    }

    private void rewrite(CurriculumNode node, int ordinal, List<CurriculumNode> subtree) {
        String oldPath = node.getPath();
        String newPath = (Objects.isNull(node.getParentId())
                        ? ""
                        : nodes.findById(node.getParentId()).orElseThrow().getPath() + ".")
                + "%04d".formatted(ordinal);
        node.setOrdinal(ordinal);
        node.setPath(newPath);
        nodes.save(node);
        for (CurriculumNode d : subtree) {
            d.setPath(newPath + d.getPath().substring(oldPath.length()));
            nodes.save(d);
        }
        log.debug("Node {} repositioned to {} ({} descendant(s))", node.getId(), newPath, subtree.size());
    }

    /** Inserts a DRAFT competency; its lineage starts with itself. */
    Competency insertCompetency(Competency.CompetencyBuilder b) {
        UUID id = Ids.next();
        return competencies.insert(b.id(id)
                .lineageKey(id)
                .expectedOutcomes(JsonNodeFactory.instance.arrayNode())
                .status(CurriculumVersionStatus.DRAFT)
                .build());
    }

    /** The wanted code, or {@code <SUBJECT>-<grade>-<n>}; a {@code ~2}, {@code ~3}… suffix keeps it unique. */
    String uniqueCode(CurriculumSubject cs, String wanted, int grade) {
        String base = !StringUtils.hasText(wanted)
                ? subjectCode(cs) + "-" + grade + "-" + (competencies.countByCurriculumSubjectId(cs.getId()) + 1)
                : wanted.strip();
        String code = base;
        for (int i = 2; competencies.existsByCurriculumSubjectIdAndCode(cs.getId(), code); i++) code = base + "~" + i;
        return code;
    }

    /** By id, not via {@code cs.getSubject()}: the read-only relation is empty on a row persisted in this transaction. */
    String subjectCode(CurriculumSubject cs) {
        return subjects.findById(cs.getSubjectId()).map(Subject::getCode).orElse(null);
    }
}
