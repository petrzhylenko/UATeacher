package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.CurriculumApi;
import ua.uateacher.contract.model.ActivateRequest;
import ua.uateacher.contract.model.AddCompetencyRequest;
import ua.uateacher.contract.model.AddCurriculumNodeRequest;
import ua.uateacher.contract.model.AddCurriculumSubjectRequest;
import ua.uateacher.contract.model.AddDependencyRequest;
import ua.uateacher.contract.model.CreateCurriculumRequest;
import ua.uateacher.contract.model.CreateCurriculumVersionRequest;
import ua.uateacher.contract.model.CreatedResponse;
import ua.uateacher.contract.model.CurriculumResponse;
import ua.uateacher.contract.model.CurriculumVersionResponse;
import ua.uateacher.contract.model.MoveCurriculumNodeRequest;
import ua.uateacher.contract.model.SubjectResponse;
import ua.uateacher.contract.model.UpdateCompetencyRequest;
import ua.uateacher.contract.model.UpdateCurriculumNodeRequest;
import ua.uateacher.service.CompetencyDependencyService;
import ua.uateacher.service.CurriculumActivationService;
import ua.uateacher.service.CurriculumEditService;
import ua.uateacher.service.CurriculumQueryService;
import ua.uateacher.service.SubjectService;

/** Curriculum console (S-03.1, S-03.2). */
@RestController
@RequiredArgsConstructor
public class CurriculumController implements CurriculumApi {
    private final SubjectService subjects;
    private final CurriculumQueryService queries;
    private final CurriculumEditService edits;
    private final CompetencyDependencyService dependencies;
    private final CurriculumActivationService activation;

    @Override
    public List<SubjectResponse> listSubjects() {
        return subjects.subjects();
    }

    @Override
    public List<CurriculumResponse> listCurricula() {
        return queries.curricula();
    }

    @Override
    public CreatedResponse createCurriculum(CreateCurriculumRequest body) {
        return new CreatedResponse(edits.createCurriculum(body));
    }

    @Override
    public CreatedResponse createCurriculumVersion(UUID id, CreateCurriculumVersionRequest body) {
        return new CreatedResponse(edits.createVersion(id, body));
    }

    @Override
    public CurriculumVersionResponse getCurriculumVersion(UUID id) {
        return queries.version(id);
    }

    @Override
    public CreatedResponse addCurriculumSubject(UUID id, AddCurriculumSubjectRequest body) {
        return new CreatedResponse(edits.addSubject(id, body));
    }

    @Override
    public CreatedResponse addCurriculumNode(UUID id, AddCurriculumNodeRequest body) {
        return new CreatedResponse(edits.addNode(id, body));
    }

    @Override
    public void activateCurriculumVersion(UUID id, ActivateRequest body) {
        activation.activate(id, body.version());
    }

    @Override
    public void updateCurriculumNode(UUID id, UpdateCurriculumNodeRequest body) {
        edits.updateNode(id, body);
    }

    @Override
    public void moveCurriculumNode(UUID id, MoveCurriculumNodeRequest body) {
        edits.moveNode(id, body);
    }

    @Override
    public void deleteCurriculumNode(UUID id) {
        edits.deleteNode(id);
    }

    @Override
    public CreatedResponse addCompetency(UUID id, AddCompetencyRequest body) {
        return new CreatedResponse(edits.addCompetency(id, body));
    }

    @Override
    public void updateCompetency(UUID id, UpdateCompetencyRequest body) {
        edits.updateCompetency(id, body);
    }

    @Override
    public void deleteCompetency(UUID id) {
        edits.deleteCompetency(id);
    }

    @Override
    public CreatedResponse addCompetencyDependency(UUID id, AddDependencyRequest body) {
        return new CreatedResponse(dependencies.add(id, body));
    }

    @Override
    public void deleteCompetencyDependency(UUID id) {
        dependencies.delete(id);
    }
}
