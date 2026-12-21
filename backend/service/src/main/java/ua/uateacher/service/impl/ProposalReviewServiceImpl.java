package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.common.dto.ProposalResponse;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.ProposalReviewService;
import ua.uateacher.service.mapper.DocumentMapper;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.validation.ProposalPayloadValidator;
import ua.uateacher.service.validation.ReviewValidator;
import ua.uateacher.service.validation.ValidationUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProposalReviewServiceImpl implements ProposalReviewService {
    private final DocumentQueryService documents;
    private final DocumentVersionRepository versions;
    private final ProposalRepository proposals;
    private final ProposalPayloadValidator payloadValidator;
    private final ReviewValidator reviewValidator;
    private final DocumentMapper mapper;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<ProposalResponse> list(UUID versionId, String status, int page, int size) {
        documents.view(versionId);
        return mapper.proposals(proposals.page(
                RequestContext.householdId(),
                versionId,
                Objects.isNull(status) ? null : ValidationUtils.parseEnum(ProposalStatus.class, status, "status"),
                PageRequest.of(Math.max(0, page), size)));
    }

    @Override
    @Transactional
    public ProposalResponse approve(UUID proposalId, int expectedVersion) {
        return decide(proposalId, expectedVersion, ProposalStatus.APPROVED, null);
    }

    @Override
    @Transactional
    public ProposalResponse reject(UUID proposalId, int expectedVersion) {
        return decide(proposalId, expectedVersion, ProposalStatus.REJECTED, null);
    }

    @Override
    @Transactional
    public ProposalResponse edit(UUID proposalId, int expectedVersion, JsonNode payload) {
        Proposal p = proposal(proposalId);
        payloadValidator.validate(p.getProposalType(), payload, documents.view(p.getDocumentVersionId()));
        return decide(proposalId, expectedVersion, ProposalStatus.EDITED, payload);
    }

    @Override
    @Transactional
    public int bulkApprove(UUID versionId, double minConfidence) {
        DocumentVersionView v = reviewValidator.requireReviewable(documents.view(versionId));
        int n = proposals.bulkApprove(
                RequestContext.householdId(),
                versionId,
                BigDecimal.valueOf(minConfidence),
                RequestContext.actor().uuid(),
                clock.instant());
        startReview(v.version());
        log.info("Bulk approval on version {}: {} proposals with confidence >= {}", versionId, n, minConfidence);
        return n;
    }

    private ProposalResponse decide(UUID proposalId, int expectedVersion, ProposalStatus status, JsonNode edited) {
        Proposal p = proposal(proposalId);
        DocumentVersionView v = reviewValidator.requireReviewable(documents.view(p.getDocumentVersionId()));
        reviewValidator.requireDecidable(p, expectedVersion);
        ProposalStatus before = p.getStatus();
        p.setStatus(status);
        if (Objects.nonNull(edited)) p.setEditedPayload(edited);
        p.setDecidedByParentId(RequestContext.actor().uuid());
        p.setDecidedAt(clock.instant());
        Proposal saved = proposals.saveAndFlush(p);
        startReview(v.version());
        log.info("Proposal {} of version {}: {} -> {}", proposalId, v.id(), before, status);
        return mapper.proposal(saved);
    }

    /** The first decision moves the version from EXTRACTED to IN_REVIEW. */
    private void startReview(DocumentVersion v) {
        if (v.getStatus() != DocumentVersionStatus.EXTRACTED) return;
        DocumentVersion fresh = versions.findById(v.getId()).orElseThrow();
        fresh.setStatus(DocumentVersionStatus.IN_REVIEW);
        versions.save(fresh);
        log.info("Version {} is IN_REVIEW", v.getId());
    }

    private Proposal proposal(UUID id) {
        return proposals
                .findByIdAndHouseholdId(id, RequestContext.householdId())
                .orElseThrow(() -> notFound("Proposal"));
    }
}
