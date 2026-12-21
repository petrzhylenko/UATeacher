package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.exception;
import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.domain.NodeType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.AddCompetencyRequest;
import ua.uateacher.contract.model.AddCurriculumNodeRequest;
import ua.uateacher.contract.model.AddCurriculumSubjectRequest;
import ua.uateacher.contract.model.CreateCurriculumRequest;
import ua.uateacher.contract.model.CreateCurriculumVersionRequest;
import ua.uateacher.contract.model.MoveCurriculumNodeRequest;
import ua.uateacher.contract.model.MoveDirection;
import ua.uateacher.contract.model.UpdateCompetencyRequest;
import ua.uateacher.contract.model.UpdateCurriculumNodeRequest;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.Curriculum;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;
import ua.uateacher.persistence.jpa.entity.Subject;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumVersionRepository;
import ua.uateacher.service.CurriculumCopyService;
import ua.uateacher.service.CurriculumEditService;
import ua.uateacher.service.SubjectService;
import ua.uateacher.service.validation.CurriculumValidator;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurriculumEditServiceImpl implements CurriculumEditService {
    private final CurriculumRepository curricula;
    private final CurriculumVersionRepository versions;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final CurriculumNodeRepository nodes;
    private final CompetencyRepository competencies;
    private final CompetencyDependencyRepository dependencies;
    private final SubjectService subjects;
    private final CurriculumSupport support;
    private final CurriculumValidator validator;
    private final CurriculumCopyService copies;

    @Override
    @Transactional
    public UUID createCurriculum(CreateCurriculumRequest c) {
        Curriculum curriculum = curricula.insert(Curriculum.builder()
                .id(Ids.next())
                .householdId(RequestContext.householdId())
                .name(c.name())
                .kind(c.kind())
                .authors(c.authors())
                .issuer(c.issuer())
                .build());
        log.info("Curriculum {} created ({})", curriculum.getId(), curriculum.getKind());
        return curriculum.getId();
    }

    @Override
    @Transactional
    public UUID createVersion(UUID curriculumId, CreateCurriculumVersionRequest c) {
        Curriculum curriculum = curricula
                .findVisible(curriculumId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Curriculum"));
        validator.requireOwned(curriculum);
        CurriculumVersion source = Objects.isNull(c.copyFromVersionId()) ? null : copySource(curriculumId, c);
        CurriculumVersion v;
        try {
            v = versions.saveAndFlush(CurriculumVersion.builder()
                    .id(Ids.next())
                    .curriculumId(curriculumId)
                    .editionLabel(c.editionLabel().strip())
                    .status(CurriculumVersionStatus.DRAFT)
                    .build());
        } catch (DataIntegrityViolationException e) {
            throw exception(ErrorCode.EDITION_EXISTS);
        }
        log.info("Curriculum version {} ({}) created in {}", v.getId(), v.getEditionLabel(), curriculumId);
        if (Objects.nonNull(source)) copies.copyContent(source.getId(), v.getId());
        return v.getId();
    }

    /** The version to copy must belong to the same curriculum. */
    private CurriculumVersion copySource(UUID curriculumId, CreateCurriculumVersionRequest c) {
        return versions.findById(c.copyFromVersionId())
                .filter(v -> v.getCurriculumId().equals(curriculumId))
                .orElseThrow(() -> notFound("Curriculum version"));
    }

    @Override
    @Transactional
    public UUID addSubject(UUID versionId, AddCurriculumSubjectRequest c) {
        support.requireDraft(versionId);
        Subject subject = subjects.requireByCode(c.subjectCode(), "subjectCode");
        validator.requireGradeRange(c.gradeFrom(), c.gradeTo());
        UUID id = support.insertSubject(versionId, subject.getId(), c.gradeFrom(), c.gradeTo())
                .getId();
        log.info(
                "Subject {} (grades {}-{}) added to version {}",
                subject.getCode(),
                c.gradeFrom(),
                c.gradeTo(),
                versionId);
        return id;
    }

    @Override
    @Transactional
    public UUID addNode(UUID versionId, AddCurriculumNodeRequest c) {
        support.requireDraft(versionId);
        CurriculumSubject cs = curriculumSubjects
                .findById(c.curriculumSubjectId())
                .filter(s -> s.getCurriculumVersionId().equals(versionId))
                .orElseThrow(() -> notFound("CurriculumSubject"));
        NodeType type = c.nodeType();
        if (Objects.nonNull(c.parentId())) {
            CurriculumNode parent = nodes.findById(c.parentId())
                    .filter(n -> n.getCurriculumSubjectId().equals(cs.getId()))
                    .orElseThrow(() -> notFound("CurriculumNode"));
            validator.requireCanContain(parent, type);
        }
        String title = c.title().strip();
        validator.requireUniqueNode(cs.getId(), c.parentId(), title);
        UUID id = support.insertNode(cs.getId(), c.parentId(), type, title, null);
        log.info("Node {} ({}) added to curriculum subject {}", id, type, cs.getId());
        return id;
    }

    @Override
    @Transactional
    public void updateNode(UUID nodeId, UpdateCurriculumNodeRequest c) {
        CurriculumNode n = node(nodeId);
        support.requireDraftSubject(n.getCurriculumSubjectId());
        if (Objects.nonNull(c.title())) n.setTitle(c.title().strip());
        nodes.save(n);
        if (Objects.nonNull(c.ordinal())) support.reposition(n, c.ordinal());
        log.info("Node {} updated", nodeId);
    }

    @Override
    @Transactional
    public void moveNode(UUID nodeId, MoveCurriculumNodeRequest c) {
        CurriculumNode n = node(nodeId);
        support.requireDraftSubject(n.getCurriculumSubjectId());
        List<CurriculumNode> siblings = nodes.findByCurriculumSubjectIdOrderByPath(n.getCurriculumSubjectId()).stream()
                .filter(x -> Objects.equals(x.getParentId(), n.getParentId()))
                .sorted(Comparator.comparingInt(CurriculumNode::getOrdinal))
                .toList();
        int i = siblings.indexOf(n);
        int j = c.direction() == MoveDirection.UP ? i - 1 : i + 1;
        if (j < 0 || j >= siblings.size()) {
            log.debug("Node {} is already at the {} edge", nodeId, c.direction());
            return;
        }
        CurriculumNode other = siblings.get(j);
        support.swap(n, other);
        log.info("Node {} moved {} (swapped with {})", nodeId, c.direction(), other.getId());
    }

    @Override
    @Transactional
    public void deleteNode(UUID nodeId) {
        CurriculumNode n = node(nodeId);
        support.requireDraftSubject(n.getCurriculumSubjectId());
        validator.requireEmptyNode(nodeId);
        nodes.delete(n);
        log.info("Node {} deleted", nodeId);
    }

    @Override
    @Transactional
    public UUID addCompetency(UUID nodeId, AddCompetencyRequest c) {
        CurriculumSubject cs = support.requireDraftSubject(node(nodeId).getCurriculumSubjectId());
        validator.requireGradeWithin(c.grade(), cs);
        String code = StringUtils.hasText(c.code()) ? c.code().strip() : support.uniqueCode(cs, null, c.grade());
        validator.requireUniqueCode(cs.getId(), code);
        Competency created = support.insertCompetency(Competency.builder()
                .curriculumSubjectId(cs.getId())
                .nodeId(nodeId)
                .code(code)
                .statement(c.statement().strip())
                .grade(c.grade())
                .sourceDocumentVersionId(c.sourceDocumentVersionId())
                .sourcePage(c.sourcePage())
                .sourceQuote(c.sourceQuote()));
        log.info("Competency {} ({}) added to node {}", created.getId(), code, nodeId);
        return created.getId();
    }

    @Override
    @Transactional
    public void updateCompetency(UUID competencyId, UpdateCompetencyRequest c) {
        Competency comp = support.visibleCompetency(competencyId);
        support.requireDraftSubject(comp.getCurriculumSubjectId());
        if (Objects.nonNull(c.code()) && !c.code().equals(comp.getCode())) {
            validator.requireUniqueCode(comp.getCurriculumSubjectId(), c.code());
            comp.setCode(c.code());
        }
        if (Objects.nonNull(c.statement())) comp.setStatement(c.statement());
        if (Objects.nonNull(c.grade())) comp.setGrade(c.grade());
        competencies.save(comp);
        log.info("Competency {} updated", competencyId);
    }

    @Override
    @Transactional
    public void deleteCompetency(UUID competencyId) {
        Competency comp = support.visibleCompetency(competencyId);
        support.requireDraftSubject(comp.getCurriculumSubjectId());
        int edges = dependencies.deleteTouching(competencyId);
        competencies.deleteById(competencyId);
        log.info("Competency {} deleted with {} dependency edge(s)", competencyId, edges);
    }

    private CurriculumNode node(UUID id) {
        return nodes.findById(id).orElseThrow(() -> notFound("CurriculumNode"));
    }
}
