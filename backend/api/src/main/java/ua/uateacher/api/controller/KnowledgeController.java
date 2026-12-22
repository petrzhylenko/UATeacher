package ua.uateacher.api.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.KnowledgeApi;
import ua.uateacher.contract.model.CompetencyMasteryResponse;
import ua.uateacher.contract.model.KnowledgeMapResponse;
import ua.uateacher.service.KnowledgeService;

/** The parent's view of a student's knowledge (S-06.6); read-only, nothing sets mastery (K3). */
@RestController
@RequiredArgsConstructor
public class KnowledgeController implements KnowledgeApi {
    private final KnowledgeService knowledge;

    @Override
    public KnowledgeMapResponse getKnowledgeMap(UUID id, UUID subjectId) {
        return knowledge.parentMap(id, subjectId);
    }

    @Override
    public CompetencyMasteryResponse getCompetencyMastery(UUID id, UUID competencyId) {
        return knowledge.parentCompetency(id, competencyId);
    }
}
