package ua.uateacher.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.ProposalType;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.CurriculumDraftService;
import ua.uateacher.service.model.ApplyCompetency;
import ua.uateacher.service.model.ApplyResult;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.model.DraftTarget;
import ua.uateacher.service.model.EnsureProgramDraft;

/** PROGRAM documents: accepted competencies go into a DRAFT curriculum version the parent activates later. */
@Component
@Slf4j
class ProgramProposalApplier extends AbstractProposalApplier {
    private final CurriculumDraftService drafts;

    ProgramProposalApplier(ProposalRepository proposals, CurriculumDraftService drafts) {
        super(proposals);
        this.drafts = drafts;
    }

    @Override
    public ExtractionKind kind() {
        return ExtractionKind.PROGRAM;
    }

    @Override
    public ApplyResult apply(DocumentVersionView v, List<Proposal> accepted) {
        DraftTarget target = drafts.ensureProgramDraft(
                new EnsureProgramDraft(v.id(), v.title(), v.subjectId(), v.gradeFrom(), v.gradeTo()));
        Map<UUID, UUID> applied = new HashMap<>();
        List<Proposal> links = new ArrayList<>();
        for (Proposal p : accepted) {
            if (p.getProposalType() == ProposalType.COMPETENCY_DEPENDENCY) {
                links.add(p);
                continue;
            }
            JsonNode pl = p.effectivePayload();
            List<String> path = new ArrayList<>();
            pl.path("nodePath").forEach(n -> path.add(n.asString()));
            int grade = pl.path("grade").asInt(0);
            if (grade < v.gradeFrom() || grade > v.gradeTo()) grade = v.gradeFrom();
            UUID id = drafts.applyCompetency(ApplyCompetency.builder()
                    .curriculumSubjectId(target.curriculumSubjectId())
                    .nodePath(path)
                    .code(pl.path("code").asString(""))
                    .statement(pl.path("statement").asString())
                    .grade(grade)
                    .sourceDocumentVersionId(v.id())
                    .sourcePage(p.getSourcePage())
                    .sourceQuote(p.getSourceQuote())
                    .proposalId(p.getId())
                    .build());
            markApplied(p, id);
            applied.put(p.getId(), id);
        }
        // links after their competencies; one whose end was rejected stays approved but unapplied (D-118)
        int linked = 0;
        for (Proposal p : links) {
            JsonNode pl = p.effectivePayload();
            UUID competency =
                    applied.get(UUID.fromString(pl.path("competencyProposalId").asString()));
            UUID prerequisite = applied.get(
                    UUID.fromString(pl.path("prerequisiteProposalId").asString()));
            if (Objects.isNull(competency) || Objects.isNull(prerequisite)) continue;
            UUID id = drafts.applyDependency(
                    competency, prerequisite, pl.path("strength").asString("RECOMMENDED"));
            if (Objects.isNull(id)) continue;
            markApplied(p, id);
            linked++;
        }
        log.info(
                "{} competencies and {} of {} prerequisite links applied to DRAFT curriculum version {}",
                applied.size(),
                linked,
                links.size(),
                target.curriculumVersionId());
        return new ApplyResult(target.curriculumVersionId(), 0);
    }
}
