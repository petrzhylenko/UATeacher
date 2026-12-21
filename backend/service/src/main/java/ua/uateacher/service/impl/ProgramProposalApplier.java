package ua.uateacher.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.ExtractionKind;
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
        for (Proposal p : accepted) {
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
        }
        log.info(
                "{} competencies applied to DRAFT curriculum version {}",
                accepted.size(),
                target.curriculumVersionId());
        return new ApplyResult(target.curriculumVersionId(), 0);
    }
}
