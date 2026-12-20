package ua.uateacher.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.service.model.CompetencyView;

/** Competencies as content processing and materials see them, always within the current household. */
public interface CompetencyQueryService {
    /** ACTIVE competencies of the household's ACTIVE versions that cover the subject (and grade, if given). */
    List<CompetencyView> active(UUID subjectId, Integer grade);

    /** Competencies the household may see, by id. */
    Map<UUID, CompetencyView> byIds(Collection<UUID> ids);

    /** The same as entities, to link them (for example to learning materials). */
    List<Competency> visibleEntities(Collection<UUID> ids);
}
