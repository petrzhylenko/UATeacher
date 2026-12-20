package ua.uateacher.service.impl;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.ProposalApplier;

/** Common part of the appliers: recording what a proposal became. */
@RequiredArgsConstructor
abstract class AbstractProposalApplier implements ProposalApplier {
    private final ProposalRepository proposals;

    protected void markApplied(Proposal p, UUID entityId) {
        Proposal fresh = proposals.findById(p.getId()).orElseThrow();
        fresh.setStatus(ProposalStatus.APPLIED);
        fresh.setAppliedEntityId(entityId);
        proposals.save(fresh);
    }
}
