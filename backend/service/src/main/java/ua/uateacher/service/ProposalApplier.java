package ua.uateacher.service;

import java.util.List;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.service.model.ApplyResult;
import ua.uateacher.service.model.DocumentVersionView;

/** Turns a version's accepted proposals into curriculum or materials; one implementation per extraction kind. */
public interface ProposalApplier {
    ExtractionKind kind();

    /** Runs in the caller's transaction; marks each proposal APPLIED. */
    ApplyResult apply(DocumentVersionView version, List<Proposal> accepted);
}
