package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.TaskType;
import ua.uateacher.persistence.jpa.entity.RubricVersion;

public interface RubricVersionRepository extends JpaRepository<RubricVersion, UUID> {
    /** ACTIVE versions for a subject and task type; the household's own rubric first, then the shared seed. */
    @Query("""
            select v from RubricVersion v join fetch v.rubric r
            where r.subjectId = :subjectId and r.taskType = :taskType
              and (r.householdId = :householdId or r.householdId is null)
              and v.status = ua.uateacher.common.domain.RubricVersionStatus.ACTIVE
            order by case when r.householdId is null then 1 else 0 end, v.version desc
            """)
    List<RubricVersion> findActive(UUID householdId, UUID subjectId, TaskType taskType);
}
