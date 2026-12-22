package ua.uateacher.persistence.jpa.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.PlanRunStatus;
import ua.uateacher.persistence.jpa.entity.PlanRun;

public interface PlanRunRepository extends JpaRepository<PlanRun, UUID> {
    Optional<PlanRun> findFirstByStudentIdAndStatusOrderByStartedAtDesc(UUID studentId, PlanRunStatus status);

    Optional<PlanRun> findByIdAndHouseholdId(UUID id, UUID householdId);

    /** One planner run per student at a time (the allocator's no-overlap guarantee holds per run). */
    @Query(
            value =
                    "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext('planner:' || CAST(:studentId AS text)))) AS l",
            nativeQuery = true)
    Integer lockStudent(UUID studentId);
}
