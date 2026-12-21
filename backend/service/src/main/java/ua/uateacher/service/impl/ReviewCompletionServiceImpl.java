package ua.uateacher.service.impl;

import java.time.Clock;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.ReviewCompletedResponse;
import ua.uateacher.messaging.producer.DocumentEventProducer;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.ProposalApplier;
import ua.uateacher.service.ReviewCompletionService;
import ua.uateacher.service.model.ApplyResult;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.validation.ReviewValidator;

@Service
@Slf4j
public class ReviewCompletionServiceImpl implements ReviewCompletionService {
    private static final List<ProposalStatus> ACCEPTED = List.of(ProposalStatus.APPROVED, ProposalStatus.EDITED);

    private final DocumentQueryService documents;
    private final DocumentVersionRepository versions;
    private final ProposalRepository proposals;
    private final LearningMaterialRepository materials;
    private final AuditService audit;
    private final DocumentEventProducer events;
    private final Clock clock;
    private final ReviewValidator validator;
    private final Map<ExtractionKind, ProposalApplier> appliers = new EnumMap<>(ExtractionKind.class);

    public ReviewCompletionServiceImpl(
            DocumentQueryService documents,
            DocumentVersionRepository versions,
            ProposalRepository proposals,
            LearningMaterialRepository materials,
            AuditService audit,
            DocumentEventProducer events,
            Clock clock,
            ReviewValidator validator,
            List<ProposalApplier> appliers) {
        this.documents = documents;
        this.versions = versions;
        this.proposals = proposals;
        this.materials = materials;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
        this.validator = validator;
        appliers.forEach(a -> this.appliers.put(a.kind(), a));
    }

    @Override
    @Transactional
    public ReviewCompletedResponse complete(UUID versionId, boolean rejectRemaining) {
        DocumentVersionView view = documents.view(versionId);
        DocumentVersion locked = versions.findLockedById(versionId).orElseThrow();
        DocumentVersionView v = validator.requireReviewable(new DocumentVersionView(view.document(), locked));
        long pending = rejectPending(versionId, rejectRemaining);

        List<Proposal> accepted = proposals.findByDocumentVersionIdAndStatusInOrderByOrdinal(versionId, ACCEPTED);
        ExtractionKind kind = v.docType().extraction();
        ApplyResult applied = Objects.isNull(kind) || accepted.isEmpty()
                ? ApplyResult.NOTHING
                : appliers.get(kind).apply(v, accepted);

        supersedePrevious(v.documentId(), versionId);
        DocumentVersion current = versions.findById(versionId).orElseThrow();
        current.setStatus(DocumentVersionStatus.ACTIVE);
        DocumentVersion activated = versions.saveAndFlush(current);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("documentVersionId", versionId.toString());
        details.put("applied", accepted.size());
        details.put("rejectedRemaining", pending);
        audit.record(AuditEntry.of("DOCUMENT_REVIEW_COMPLETED", "Document", v.documentId(), details));
        events.activated(DocumentEventProducer.Activated.builder()
                .documentId(v.documentId())
                .versionId(versionId)
                .aggregateVersion(activated.getVersion())
                .docType(v.docType().name())
                .appliedProposals(accepted.size())
                .materialsCreated(applied.materialsCreated())
                .subjectId(v.subjectId())
                .curriculumVersionId(applied.curriculumVersionId())
                .build());
        log.info(
                "Review of version {} completed: {} applied, {} rejected as remaining, {} materials, curriculum version {}",
                versionId,
                accepted.size(),
                pending,
                applied.materialsCreated(),
                applied.curriculumVersionId());
        return new ReviewCompletedResponse(
                versionId, accepted.size(), applied.curriculumVersionId(), applied.materialsCreated());
    }

    /** @return how many PENDING proposals were rejected */
    private long rejectPending(UUID versionId, boolean rejectRemaining) {
        long pending = proposals.countByDocumentVersionIdAndStatus(versionId, ProposalStatus.PENDING);
        validator.requireAllDecided(pending, rejectRemaining);
        if (pending == 0) return 0;
        proposals.rejectPending(versionId, RequestContext.actor().uuid(), clock.instant());
        return pending;
    }

    private void supersedePrevious(UUID documentId, UUID versionId) {
        versions.findByDocumentIdAndStatus(documentId, DocumentVersionStatus.ACTIVE)
                .filter(previous -> !previous.getId().equals(versionId))
                .ifPresent(previous -> {
                    previous.setStatus(DocumentVersionStatus.SUPERSEDED);
                    versions.save(previous);
                    int retired = materials.retireVersion(previous.getId());
                    log.info("Version {} SUPERSEDED by {}; {} materials retired", previous.getId(), versionId, retired);
                });
    }
}
