package ua.uateacher.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.dto.ActivateRequest;
import ua.uateacher.common.dto.AddCompetencyRequest;
import ua.uateacher.common.dto.AddCurriculumNodeRequest;
import ua.uateacher.common.dto.AddCurriculumSubjectRequest;
import ua.uateacher.common.dto.AddDependencyRequest;
import ua.uateacher.common.dto.CreateCurriculumRequest;
import ua.uateacher.common.dto.CreateCurriculumVersionRequest;
import ua.uateacher.common.dto.CreatedResponse;
import ua.uateacher.common.dto.CurriculumResponse;
import ua.uateacher.common.dto.CurriculumVersionResponse;
import ua.uateacher.common.dto.SubjectResponse;
import ua.uateacher.common.dto.UpdateCompetencyRequest;
import ua.uateacher.common.dto.UpdateCurriculumNodeRequest;
import ua.uateacher.service.CompetencyDependencyService;
import ua.uateacher.service.CurriculumActivationService;
import ua.uateacher.service.CurriculumEditService;
import ua.uateacher.service.CurriculumQueryService;
import ua.uateacher.service.SubjectService;

/** Curriculum console (ARCH-06 §6.2, S-03.1, S-03.2). */
@RestController
@RequestMapping("/api/parent")
@RequiredArgsConstructor
public class CurriculumController {
    private final SubjectService subjects;
    private final CurriculumQueryService queries;
    private final CurriculumEditService edits;
    private final CompetencyDependencyService dependencies;
    private final CurriculumActivationService activation;

    @GetMapping("/subjects")
    public List<SubjectResponse> subjects() {
        return subjects.subjects();
    }

    @GetMapping("/curricula")
    public List<CurriculumResponse> curricula() {
        return queries.curricula();
    }

    @PostMapping("/curricula")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedResponse create(@Valid @RequestBody CreateCurriculumRequest body) {
        return new CreatedResponse(edits.createCurriculum(body));
    }

    @PostMapping("/curricula/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedResponse createVersion(
            @PathVariable UUID id, @Valid @RequestBody CreateCurriculumVersionRequest body) {
        return new CreatedResponse(edits.createVersion(id, body));
    }

    @GetMapping("/curriculum-versions/{id}")
    public CurriculumVersionResponse version(@PathVariable UUID id) {
        return queries.version(id);
    }

    @PostMapping("/curriculum-versions/{id}/subjects")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedResponse addSubject(@PathVariable UUID id, @Valid @RequestBody AddCurriculumSubjectRequest body) {
        return new CreatedResponse(edits.addSubject(id, body));
    }

    @PostMapping("/curriculum-versions/{id}/nodes")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedResponse addNode(@PathVariable UUID id, @Valid @RequestBody AddCurriculumNodeRequest body) {
        return new CreatedResponse(edits.addNode(id, body));
    }

    @PostMapping("/curriculum-versions/{id}/activate")
    public void activate(@PathVariable UUID id, @Valid @RequestBody ActivateRequest body) {
        activation.activate(id, body.version());
    }

    @PatchMapping("/curriculum-nodes/{id}")
    public void updateNode(@PathVariable UUID id, @Valid @RequestBody UpdateCurriculumNodeRequest body) {
        edits.updateNode(id, body);
    }

    @DeleteMapping("/curriculum-nodes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNode(@PathVariable UUID id) {
        edits.deleteNode(id);
    }

    @PostMapping("/curriculum-nodes/{id}/competencies")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedResponse addCompetency(@PathVariable UUID id, @Valid @RequestBody AddCompetencyRequest body) {
        return new CreatedResponse(edits.addCompetency(id, body));
    }

    @PatchMapping("/competencies/{id}")
    public void updateCompetency(@PathVariable UUID id, @Valid @RequestBody UpdateCompetencyRequest body) {
        edits.updateCompetency(id, body);
    }

    @DeleteMapping("/competencies/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCompetency(@PathVariable UUID id) {
        edits.deleteCompetency(id);
    }

    @PostMapping("/competencies/{id}/dependencies")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedResponse addDependency(@PathVariable UUID id, @Valid @RequestBody AddDependencyRequest body) {
        return new CreatedResponse(dependencies.add(id, body));
    }

    @DeleteMapping("/competency-dependencies/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDependency(@PathVariable UUID id) {
        dependencies.delete(id);
    }
}
