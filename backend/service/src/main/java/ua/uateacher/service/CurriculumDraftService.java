package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.service.model.ApplyCompetency;
import ua.uateacher.service.model.DraftTarget;
import ua.uateacher.service.model.EnsureProgramDraft;

/** Writes approved PROGRAM proposals into a DRAFT curriculum version (CT1, D-90). */
public interface CurriculumDraftService {
    /** Prepares (or reuses) the DRAFT the document version's proposals are applied to. */
    DraftTarget ensureProgramDraft(EnsureProgramDraft command);

    /** Adds one competency and the missing nodes of its path; returns the competency id. */
    UUID applyCompetency(ApplyCompetency command);
}
