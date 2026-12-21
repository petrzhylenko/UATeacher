package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.contract.model.AddCompetencyRequest;
import ua.uateacher.contract.model.AddCurriculumNodeRequest;
import ua.uateacher.contract.model.AddCurriculumSubjectRequest;
import ua.uateacher.contract.model.CreateCurriculumRequest;
import ua.uateacher.contract.model.CreateCurriculumVersionRequest;
import ua.uateacher.contract.model.MoveCurriculumNodeRequest;
import ua.uateacher.contract.model.UpdateCompetencyRequest;
import ua.uateacher.contract.model.UpdateCurriculumNodeRequest;

/** Structure edits of the parent console (S-03.1). Allowed only on DRAFT versions of the household (C3). */
public interface CurriculumEditService {
    UUID createCurriculum(CreateCurriculumRequest request);

    UUID createVersion(UUID curriculumId, CreateCurriculumVersionRequest request);

    UUID addSubject(UUID versionId, AddCurriculumSubjectRequest request);

    UUID addNode(UUID versionId, AddCurriculumNodeRequest request);

    void updateNode(UUID nodeId, UpdateCurriculumNodeRequest request);

    /** Swaps the node with its neighbour; nothing happens at the edge. */
    void moveNode(UUID nodeId, MoveCurriculumNodeRequest request);

    void deleteNode(UUID nodeId);

    UUID addCompetency(UUID nodeId, AddCompetencyRequest request);

    void updateCompetency(UUID competencyId, UpdateCompetencyRequest request);

    void deleteCompetency(UUID competencyId);
}
