package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.common.dto.AddCompetencyRequest;
import ua.uateacher.common.dto.AddCurriculumNodeRequest;
import ua.uateacher.common.dto.AddCurriculumSubjectRequest;
import ua.uateacher.common.dto.CreateCurriculumRequest;
import ua.uateacher.common.dto.CreateCurriculumVersionRequest;
import ua.uateacher.common.dto.UpdateCompetencyRequest;
import ua.uateacher.common.dto.UpdateCurriculumNodeRequest;

/** Structure edits of the parent console (S-03.1). Allowed only on DRAFT versions of the household (C3). */
public interface CurriculumEditService {
    UUID createCurriculum(CreateCurriculumRequest request);

    UUID createVersion(UUID curriculumId, CreateCurriculumVersionRequest request);

    UUID addSubject(UUID versionId, AddCurriculumSubjectRequest request);

    UUID addNode(UUID versionId, AddCurriculumNodeRequest request);

    void updateNode(UUID nodeId, UpdateCurriculumNodeRequest request);

    void deleteNode(UUID nodeId);

    UUID addCompetency(UUID nodeId, AddCompetencyRequest request);

    void updateCompetency(UUID competencyId, UpdateCompetencyRequest request);

    void deleteCompetency(UUID competencyId);
}
