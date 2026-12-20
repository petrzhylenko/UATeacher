package ua.uateacher.persistence.jpa.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.persistence.jpa.entity.Proposal;

/** Versioned entity: parent decisions go through {@code save} with optimistic locking. */
public interface ProposalRepository extends JpaRepository<Proposal, UUID> {
    /** One page of a version's proposals, optionally of one status. */
    @Query("""
            select p from Proposal p
            where p.householdId = :householdId and p.documentVersionId = :versionId
              and (:status is null or p.status = :status)
            order by p.ordinal
            """)
    List<Proposal> page(UUID householdId, UUID versionId, ProposalStatus status, Pageable page);

    Optional<Proposal> findByIdAndHouseholdId(UUID id, UUID householdId);

    List<Proposal> findByDocumentVersionIdAndStatusInOrderByOrdinal(
            UUID documentVersionId, Collection<ProposalStatus> statuses);

    long countByDocumentVersionIdAndStatus(UUID documentVersionId, ProposalStatus status);

    /** Before re-extraction: proposals not yet applied are dropped. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from Proposal p
            where p.documentVersionId = :versionId and p.status <> ua.uateacher.common.domain.ProposalStatus.APPLIED
            """)
    int deleteUnapplied(UUID versionId);

    /** Clean, verified, confident proposals only (D-88). Native: needs {@code jsonb_exists_any}. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE content.proposal SET status = 'APPROVED', decided_by_parent_id = :parentId, decided_at = :at,
              version = version + 1
            WHERE household_id = :householdId AND document_version_id = :versionId AND status = 'PENDING'
              AND quote_verified AND COALESCE(confidence, 0) >= :minConfidence
              AND NOT jsonb_exists_any(issues, array['DUPLICATE','AMBIGUOUS_GRADE','COMPOUND','UNCLEAR_TEXT',
                                                     'UNKNOWN_REF','PAGE_OUT_OF_CHUNK'])
            """, nativeQuery = true)
    int bulkApprove(UUID householdId, UUID versionId, BigDecimal minConfidence, UUID parentId, Instant at);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Proposal p
            set p.status = ua.uateacher.common.domain.ProposalStatus.REJECTED, p.decidedByParentId = :parentId,
                p.decidedAt = :at, p.version = p.version + 1
            where p.documentVersionId = :versionId and p.status = ua.uateacher.common.domain.ProposalStatus.PENDING
            """)
    int rejectPending(UUID versionId, UUID parentId, Instant at);
}
