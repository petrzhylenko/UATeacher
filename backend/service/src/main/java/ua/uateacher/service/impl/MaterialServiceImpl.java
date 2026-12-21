package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.LessonSummaryResponse;
import ua.uateacher.contract.model.MaterialDetailResponse;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.MaterialService;
import ua.uateacher.service.SubjectService;
import ua.uateacher.service.mapper.MaterialMapper;
import ua.uateacher.service.model.CompetencyView;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MaterialServiceImpl implements MaterialService {
    private final LearningMaterialRepository materials;
    private final SubjectService subjects;
    private final CompetencyQueryService competencies;
    private final MaterialMapper mapper;

    @Override
    public List<LessonSummaryResponse> lessons(String subjectCode, Integer grade, UUID documentVersionId) {
        UUID subjectId = StringUtils.hasText(subjectCode)
                ? subjects.requireByCode(subjectCode, "subjectCode").getId()
                : null;
        return materials.lessons(RequestContext.householdId(), subjectId, grade, documentVersionId).stream()
                .map(l -> new LessonSummaryResponse(mapper.material(l), materials.countByParentMaterialId(l.getId())))
                .toList();
    }

    @Override
    public MaterialDetailResponse material(UUID id) {
        LearningMaterial m = materials
                .findByIdAndHouseholdId(id, RequestContext.householdId())
                .orElseThrow(() -> notFound("LearningMaterial"));
        List<CompetencyView> linked =
                competencies
                        .byIds(m.getCompetencies().stream()
                                .map(Competency::getId)
                                .toList())
                        .values()
                        .stream()
                        .sorted(Comparator.comparing(CompetencyView::code))
                        .toList();
        return new MaterialDetailResponse(
                mapper.material(m),
                m.getTextContent(),
                mapper.withText(materials.findByParentMaterialIdOrderByOrdinal(id)),
                mapper.competencies(linked));
    }
}
