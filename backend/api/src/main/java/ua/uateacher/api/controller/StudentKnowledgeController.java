package ua.uateacher.api.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.student.api.StudentKnowledgeApi;
import ua.uateacher.contract.student.model.CompetencyMasteryResponse;
import ua.uateacher.contract.student.model.KnowledgeMapResponse;
import ua.uateacher.service.KnowledgeService;

/** The student's own knowledge map (S-06.6). */
@RestController
@RequiredArgsConstructor
public class StudentKnowledgeController implements StudentKnowledgeApi {
    private final KnowledgeService knowledge;

    @Override
    public KnowledgeMapResponse getMyKnowledgeMap(UUID subjectId) {
        return knowledge.studentMap(subjectId);
    }

    @Override
    public CompetencyMasteryResponse getMyCompetencyMastery(UUID competencyId) {
        return knowledge.studentCompetency(competencyId);
    }
}
