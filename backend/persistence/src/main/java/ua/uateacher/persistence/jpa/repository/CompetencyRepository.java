package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.persistence.jpa.entity.Competency;

public interface CompetencyRepository extends JpaRepository<Competency, UUID>, WithInsert<Competency> {
    boolean existsByCurriculumSubjectIdAndCode(UUID curriculumSubjectId, String code);

    int countByCurriculumSubjectId(UUID curriculumSubjectId);

    boolean existsByNodeId(UUID nodeId);

    /** The competency and those linked to it by EQUIVALENT mappings: they share a lineage key (ARCH-01 §3.4). */
    @Query(
            "select c.id from Competency c where c.lineageKey = (select x.lineageKey from Competency x where x.id = :id)")
    List<UUID> findLineageIds(UUID id);

    List<Competency> findByCurriculumSubjectIdOrderByCode(UUID curriculumSubjectId);

    /** ACTIVE competencies of the household's ACTIVE versions for the subject (and grade, if given). */
    @Query("""
            select c from Competency c
              join c.curriculumSubject cs
              join cs.curriculumVersion v
              join v.curriculum cu
            where (cu.householdId = :householdId or cu.householdId is null)
              and v.status = ua.uateacher.common.domain.CurriculumVersionStatus.ACTIVE
              and c.status = ua.uateacher.common.domain.CurriculumVersionStatus.ACTIVE
              and cs.subjectId = :subjectId
              and (:grade is null or c.grade = :grade)
            order by c.code
            """)
    List<Competency> active(UUID householdId, UUID subjectId, Integer grade);

    /** Competencies the household may see, by id. */
    @Query("""
            select c from Competency c
              join c.curriculumSubject cs
              join cs.curriculumVersion v
              join v.curriculum cu
            where (cu.householdId = :householdId or cu.householdId is null) and c.id in :ids
            """)
    List<Competency> visible(UUID householdId, Collection<UUID> ids);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Competency c set c.status = :status
            where c.curriculumSubjectId in
              (select cs.id from CurriculumSubject cs where cs.curriculumVersionId = :versionId)
            """)
    int setStatusForVersion(UUID versionId, CurriculumVersionStatus status);
}
