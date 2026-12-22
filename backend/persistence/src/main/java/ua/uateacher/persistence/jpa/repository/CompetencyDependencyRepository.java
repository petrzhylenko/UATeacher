package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.CompetencyDependency;

public interface CompetencyDependencyRepository
        extends JpaRepository<CompetencyDependency, UUID>, WithInsert<CompetencyDependency> {
    boolean existsByCompetencyIdAndPrerequisiteId(UUID competencyId, UUID prerequisiteId);

    /** REQUIRED prerequisite edges of the given competencies, with both ends (ARCH-01 §5.3 gating). */
    @Query("""
            select d from CompetencyDependency d join fetch d.prerequisite
            where d.competencyId in :ids and d.strength = 'REQUIRED'
            """)
    List<CompetencyDependency> findRequiredOf(java.util.Collection<UUID> ids);

    /** Competencies that need the given one as a REQUIRED prerequisite (ARCH-01 §5.3). */
    @Query("select d.competencyId from CompetencyDependency d where d.prerequisiteId = :id and d.strength = 'REQUIRED'")
    List<UUID> findRequiredDependents(UUID id);

    @Query("""
            select d from CompetencyDependency d
            where d.competency.curriculumSubject.curriculumVersionId = :versionId
            """)
    List<CompetencyDependency> ofVersion(UUID versionId);

    /** Every edge between non-retired competencies (C4 is global; C5 allows edges across versions). */
    @Query("""
            select d from CompetencyDependency d
            where d.competency.status <> ua.uateacher.common.domain.CurriculumVersionStatus.RETIRED
              and d.prerequisite.status <> ua.uateacher.common.domain.CurriculumVersionStatus.RETIRED
            """)
    List<CompetencyDependency> liveEdges();

    /** Serializes graph changes until the transaction ends. */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext('curriculum-dag'))) AS l", nativeQuery = true)
    Integer lockGraph();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from CompetencyDependency d where d.competencyId = :competencyId or d.prerequisiteId = :competencyId")
    int deleteTouching(UUID competencyId);
}
