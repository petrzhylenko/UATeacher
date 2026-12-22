package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.KnowledgeApi;
import ua.uateacher.contract.model.CompetencyMasteryResponse;
import ua.uateacher.contract.model.GatingCheckResponse;
import ua.uateacher.contract.model.GatingOverrideRequest;
import ua.uateacher.contract.model.GatingOverrideResponse;
import ua.uateacher.contract.model.KnowledgeMapResponse;
import ua.uateacher.service.GatingService;
import ua.uateacher.service.KnowledgeService;

/** The parent's view of a student's knowledge (S-06.6) and gating overrides (S-06.5); nothing sets mastery (K3). */
@RestController
@RequiredArgsConstructor
public class KnowledgeController implements KnowledgeApi {
    private final KnowledgeService knowledge;
    private final GatingService gating;

    @Override
    public KnowledgeMapResponse getKnowledgeMap(UUID id, UUID subjectId) {
        return knowledge.parentMap(id, subjectId);
    }

    @Override
    public CompetencyMasteryResponse getCompetencyMastery(UUID id, UUID competencyId) {
        return knowledge.parentCompetency(id, competencyId);
    }

    @Override
    public List<GatingOverrideResponse> listGatingOverrides(UUID id) {
        return gating.overrides(id);
    }

    @Override
    public GatingOverrideResponse createGatingOverride(UUID id, GatingOverrideRequest request) {
        return gating.create(id, request);
    }

    @Override
    public GatingOverrideResponse revokeGatingOverride(UUID id) {
        return gating.revoke(id);
    }

    @Override
    public GatingCheckResponse getTaskGating(UUID id) {
        return gating.taskGating(id);
    }
}
