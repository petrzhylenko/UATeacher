package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.EvidenceSource;
import ua.uateacher.common.domain.EvidenceStatus;
import ua.uateacher.persistence.jpa.entity.CompetencyEvidence;

public interface CompetencyEvidenceRepository extends JpaRepository<CompetencyEvidence, UUID> {
    boolean existsBySourceTypeAndSourceId(EvidenceSource sourceType, UUID sourceId);

    List<CompetencyEvidence> findBySourceIdAndStatus(UUID sourceId, EvidenceStatus status);

    /** All evidence of the student for the given competencies (a lineage group), oldest first. */
    List<CompetencyEvidence> findByStudentIdAndCompetencyIdInOrderByObservedAtAsc(
            UUID studentId, Collection<UUID> competencyIds);

    /** Household, student and competency of every evidence row, optionally of one student (for rebuilds). */
    @Query("""
            select distinct e.householdId, e.studentId, e.competencyId from CompetencyEvidence e
            where :studentId is null or e.studentId = :studentId
            """)
    List<Object[]> findPairs(UUID studentId);
}
