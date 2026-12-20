package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;

/** Versioned entity: activation and retirement go through {@code save} with optimistic locking. */
public interface CurriculumVersionRepository extends JpaRepository<CurriculumVersion, UUID> {
    List<CurriculumVersion> findByCurriculumIdOrderByCreatedAtDesc(UUID curriculumId);

    List<CurriculumVersion> findByCurriculumIdAndStatus(UUID curriculumId, CurriculumVersionStatus status);

    /** The DRAFT a PROGRAM document's proposals are applied to (one per document version, D-90). */
    @Query("""
            select v from CurriculumVersion v
            where v.sourceDocumentVersionId = :documentVersionId and v.curriculum.householdId = :householdId
              and v.status = ua.uateacher.common.domain.CurriculumVersionStatus.DRAFT
            """)
    Optional<CurriculumVersion> findDraftFromDocument(UUID documentVersionId, UUID householdId);

    @Query("select count(c) from Competency c where c.curriculumSubject.curriculumVersionId = :versionId")
    long countCompetencies(UUID versionId);
}
