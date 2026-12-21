package ua.uateacher.service.mapper;

import java.util.List;
import org.mapstruct.Mapper;
import ua.uateacher.contract.model.CompetencyDependencyResponse;
import ua.uateacher.contract.model.CompetencyResponse;
import ua.uateacher.contract.model.SubjectResponse;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;
import ua.uateacher.persistence.jpa.entity.Subject;

/** Curriculum entities → API DTOs (ARCH-06 §6.2). Trees are assembled by the service. */
@Mapper
public interface CurriculumMapper {
    SubjectResponse subject(Subject s);

    List<SubjectResponse> subjects(List<Subject> s);

    CompetencyResponse competency(Competency c);

    List<CompetencyResponse> competencies(List<Competency> c);

    CompetencyDependencyResponse dependency(CompetencyDependency d);

    List<CompetencyDependencyResponse> dependencies(List<CompetencyDependency> d);
}
