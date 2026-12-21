package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;

public interface CurriculumSubjectRepository
        extends JpaRepository<CurriculumSubject, UUID>, WithInsert<CurriculumSubject> {
    List<CurriculumSubject> findByCurriculumVersionId(UUID curriculumVersionId);

    /** Subjects of ACTIVE versions, own or shared, that cover the grade: what a student can be enrolled in. */
    @Query("""
            select cs from CurriculumSubject cs
              join fetch cs.curriculumVersion v
              join fetch v.curriculum c
             where cs.subjectId = :subjectId
               and :grade between cs.gradeFrom and cs.gradeTo
               and v.status = ua.uateacher.common.domain.CurriculumVersionStatus.ACTIVE
               and (c.householdId is null or c.householdId = :householdId)
             order by c.name, v.editionLabel""")
    List<CurriculumSubject> findEnrollable(UUID householdId, UUID subjectId, int grade);
}
