package ua.uateacher.service.mapper;

import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import ua.uateacher.common.dto.CompetencyRefResponse;
import ua.uateacher.common.dto.MaterialResponse;
import ua.uateacher.common.dto.MaterialWithTextResponse;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.service.model.CompetencyView;

/** Learning materials → API DTOs. */
@Mapper
public interface MaterialMapper {
    MaterialResponse material(LearningMaterial m);

    @Mapping(target = "material", source = ".")
    MaterialWithTextResponse withText(LearningMaterial m);

    List<MaterialWithTextResponse> withText(List<LearningMaterial> m);

    CompetencyRefResponse competency(CompetencyView c);

    List<CompetencyRefResponse> competencies(List<CompetencyView> c);
}
