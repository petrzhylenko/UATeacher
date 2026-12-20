package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.DependencyOrigin;
import ua.uateacher.common.dto.AddDependencyRequest;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;
import ua.uateacher.persistence.jpa.repository.CompetencyDependencyRepository;
import ua.uateacher.service.CompetencyDependencyService;
import ua.uateacher.service.validation.CurriculumValidator;

@Service
@RequiredArgsConstructor
@Slf4j
public class CompetencyDependencyServiceImpl implements CompetencyDependencyService {
    private final CompetencyDependencyRepository dependencies;
    private final CurriculumSupport support;
    private final CurriculumValidator validator;

    @Override
    @Transactional
    public UUID add(UUID competencyId, AddDependencyRequest c) {
        support.visibleCompetency(competencyId);
        support.visibleCompetency(c.prerequisiteId());
        dependencies.lockGraph();
        Map<UUID, Set<UUID>> graph = new HashMap<>();
        for (CompetencyDependency d : dependencies.liveEdges())
            graph.computeIfAbsent(d.getCompetencyId(), k -> new HashSet<>()).add(d.getPrerequisiteId());
        validator.requireAcyclicNewEdge(competencyId, c.prerequisiteId(), graph);
        CompetencyDependency d = dependencies.insert(CompetencyDependency.builder()
                .id(Ids.next())
                .competencyId(competencyId)
                .prerequisiteId(c.prerequisiteId())
                .strength(c.strength())
                .origin(DependencyOrigin.PARENT_MANUAL)
                .approvedByParentId(RequestContext.actor().uuid())
                .build());
        log.info("Dependency {} added: {} requires {}", d.getId(), competencyId, c.prerequisiteId());
        return d.getId();
    }

    @Override
    @Transactional
    public void delete(UUID dependencyId) {
        CompetencyDependency d = dependencies
                .findById(dependencyId)
                .orElseThrow(() -> notFound("CompetencyDependency"));
        support.visibleCompetency(d.getCompetencyId());
        dependencies.delete(d);
        log.info("Dependency {} deleted", dependencyId);
    }
}
