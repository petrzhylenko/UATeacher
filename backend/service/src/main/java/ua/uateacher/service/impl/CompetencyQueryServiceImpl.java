package ua.uateacher.service.impl;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumNodeRepository;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.model.CompetencyView;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompetencyQueryServiceImpl implements CompetencyQueryService {
    private final CompetencyRepository competencies;
    private final CurriculumNodeRepository nodes;

    @Override
    public List<CompetencyView> active(UUID subjectId, Integer grade) {
        return views(competencies.active(RequestContext.householdId(), subjectId, grade));
    }

    @Override
    public Map<UUID, CompetencyView> byIds(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return views(visibleEntities(ids)).stream().collect(Collectors.toMap(CompetencyView::id, Function.identity()));
    }

    @Override
    public List<Competency> visibleEntities(Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : competencies.visible(RequestContext.householdId(), ids);
    }

    private List<CompetencyView> views(List<Competency> list) {
        Map<UUID, String> subjectCodes = new HashMap<>();
        return list.stream()
                .map(c -> new CompetencyView(
                        c.getId(),
                        c.getCode(),
                        c.getStatement(),
                        c.getGrade(),
                        c.getCurriculumSubjectId(),
                        subjectCodes.computeIfAbsent(
                                c.getCurriculumSubjectId(),
                                k -> c.getCurriculumSubject().getSubject().getCode()),
                        nodes.pathTitles(c.getNodeId()),
                        c.getStatus().name()))
                .toList();
    }
}
