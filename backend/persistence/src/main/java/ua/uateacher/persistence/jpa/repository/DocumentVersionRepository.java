package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;

/** Versioned entity: {@code save} inserts new versions and updates existing ones optimistically. */
public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, UUID> {
    @Query("select coalesce(max(v.versionNo), 0) + 1 from DocumentVersion v where v.documentId = :documentId")
    int nextVersionNo(UUID documentId);

    /** An earlier upload of the same file in the household (dedup, T-04.1.2). */
    @Query("""
            select v from DocumentVersion v
            where v.document.householdId = :householdId and v.sha256 = :sha256
            order by v.createdAt limit 1
            """)
    Optional<DocumentVersion> findFirstInHousehold(UUID householdId, String sha256);

    /** The version, if its document belongs to the household. */
    @Query("select v from DocumentVersion v where v.id = :id and v.document.householdId = :householdId")
    Optional<DocumentVersion> findInHousehold(UUID id, UUID householdId);

    List<DocumentVersion> findByDocumentIdOrderByVersionNoDesc(UUID documentId);

    Optional<DocumentVersion> findFirstByDocumentIdOrderByVersionNoDesc(UUID documentId);

    Optional<DocumentVersion> findByDocumentIdAndStatus(UUID documentId, DocumentVersionStatus status);

    List<DocumentVersion> findByStatus(DocumentVersionStatus status);

    /** Row lock until the transaction ends (job start, review completion). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from DocumentVersion v where v.id = :id")
    Optional<DocumentVersion> findLockedById(UUID id);
}
