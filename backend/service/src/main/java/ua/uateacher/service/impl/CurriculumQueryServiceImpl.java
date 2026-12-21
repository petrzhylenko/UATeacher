package ua.uateacher.service.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.dto.CompetencyResponse;
import ua.uateacher.common.dto.CurriculumNodeResponse;
import ua.uateacher.common.dto.CurriculumResponse;
import ua.uateacher.common.dto.CurriculumSubjectTreeResponse;
import ua.uateacher.common.dto.CurriculumVersionResponse;
import ua.uateacher.common.dto.CurriculumVersionSummaryResponse;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.Curriculum;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumVersionRepository;
import ua.uateacher.service.CurriculumQueryService;
import ua.uateacher.service.mapper.CurriculumMapper;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CurriculumQueryServiceImpl implements CurriculumQueryService {
    private final CurriculumRepository curricula;
    private final CurriculumVersionRepository versions;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final CurriculumNodeRepository nodes;
    private final CompetencyRepository competencies;
    private final CompetencyDependencyRepository dependencies;
    private final CurriculumSupport support;
    private final CurriculumMapper mapper;

    @Override
    public List<CurriculumResponse> curricula() {
        return curricula.visibleTo(RequestContext.householdId()).stream()
                .map(this::curriculum)
                .toList();
    }

    private CurriculumResponse curriculum(Curriculum c) {
        return new CurriculumResponse(
                c.getId(),
                c.getName(),
                c.getKind().name(),
                c.getAuthors(),
                c.getIssuer(),
                Objects.isNull(c.getHouseholdId()),
                versions.findByCurriculumIdOrderByCreatedAtDesc(c.getId()).stream()
                        .map(this::summary)
                        .toList());
    }

    private CurriculumVersionSummaryResponse summary(CurriculumVersion v) {
        return new CurriculumVersionSummaryResponse(
                v.getId(),
                v.getEditionLabel(),
                v.getStatus().name(),
                v.getSourceDocumentVersionId(),
                v.getActivatedAt(),
                (int) versions.countCompetencies(v.getId()));
    }

    @Override
    public CurriculumVersionResponse version(UUID versionId) {
        OwnedVersion ov = support.loadVersion(versionId);
        CurriculumVersion v = ov.version();
        List<CurriculumSubject> subjectsOfVersion =
                new ArrayList<>(curriculumSubjects.findByCurriculumVersionId(versionId));
        subjectsOfVersion.sort(
                Comparator.comparing((CurriculumSubject s) -> s.getSubject().getNameUk())
                        .thenComparing(CurriculumSubject::getGradeFrom));
        return CurriculumVersionResponse.builder()
                .id(v.getId())
                .curriculumId(v.getCurriculumId())
                .curriculumName(ov.curriculum().getName())
                .editionLabel(v.getEditionLabel())
                .status(v.getStatus().name())
                .sourceDocumentVersionId(v.getSourceDocumentVersionId())
                .activatedAt(v.getActivatedAt())
                .version(v.getVersion())
                .subjects(subjectsOfVersion.stream().map(this::subjectTree).toList())
                .dependencies(mapper.dependencies(dependencies.ofVersion(versionId)))
                .build();
    }

    private CurriculumSubjectTreeResponse subjectTree(CurriculumSubject cs) {
        Map<UUID, List<CompetencyResponse>> byNode =
                competencies.findByCurriculumSubjectIdOrderByCode(cs.getId()).stream()
                        .collect(Collectors.groupingBy(
                                Competency::getNodeId,
                                LinkedHashMap::new,
                                Collectors.mapping(mapper::competency, Collectors.toList())));
        Map<UUID, List<CurriculumNode>> children = new HashMap<>();
        for (CurriculumNode n : nodes.findByCurriculumSubjectIdOrderByPath(cs.getId()))
            children.computeIfAbsent(n.getParentId(), k -> new ArrayList<>()).add(n);
        var subject = cs.getSubject();
        return new CurriculumSubjectTreeResponse(
                cs.getId(),
                subject.getId(),
                subject.getCode(),
                subject.getNameUk(),
                cs.getGradeFrom(),
                cs.getGradeTo(),
                subtree(null, children, byNode));
    }

    private static List<CurriculumNodeResponse> subtree(
            UUID parent, Map<UUID, List<CurriculumNode>> children, Map<UUID, List<CompetencyResponse>> byNode) {
        return children.getOrDefault(parent, List.of()).stream()
                .sorted(Comparator.comparingInt(CurriculumNode::getOrdinal))
                .map(n -> new CurriculumNodeResponse(
                        n.getId(),
                        n.getParentId(),
                        n.getNodeType().name(),
                        n.getTitle(),
                        n.getOrdinal(),
                        subtree(n.getId(), children, byNode),
                        byNode.getOrDefault(n.getId(), List.of())))
                .toList();
    }
}
