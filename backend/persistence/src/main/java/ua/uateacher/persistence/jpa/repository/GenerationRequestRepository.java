package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.TaskGenerationStatus;
import ua.uateacher.persistence.jpa.entity.GenerationRequest;

public interface GenerationRequestRepository extends JpaRepository<GenerationRequest, UUID> {
    Optional<GenerationRequest> findByIdAndHouseholdId(UUID id, UUID householdId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from GenerationRequest r where r.id = :id")
    Optional<GenerationRequest> findLockedById(UUID id);

    @Query("""
            select r from GenerationRequest r join fetch r.lessonMaterial
            where r.householdId = :householdId and r.studentId = :studentId
            order by r.createdAt desc limit 50
            """)
    List<GenerationRequest> findRecent(UUID householdId, UUID studentId);

    List<GenerationRequest> findByStatus(TaskGenerationStatus status);

    /** Whether the student had a generation request for the lesson since the given time (supply guard). */
    @Query("""
            select count(r) > 0 from GenerationRequest r
            where r.studentId = :studentId and r.lessonMaterialId = :lessonId and r.createdAt > :since
            """)
    boolean requestedSince(UUID studentId, UUID lessonId, java.time.Instant since);

    /** Whether the lesson has a request for the student that did not fail (queued, running or done). */
    @Query("""
            select count(r) > 0 from GenerationRequest r
            where r.studentId = :studentId and r.lessonMaterialId = :lessonId
              and r.status <> ua.uateacher.common.domain.TaskGenerationStatus.FAILED
            """)
    boolean hasLiveOrDone(UUID studentId, UUID lessonId);

    /** Requests of an enrollment still being generated. */
    @Query("""
            select count(r) from GenerationRequest r
            where r.enrollmentId = :enrollmentId
              and r.status in (ua.uateacher.common.domain.TaskGenerationStatus.QUEUED,
                               ua.uateacher.common.domain.TaskGenerationStatus.RUNNING)
            """)
    long countPending(UUID enrollmentId);

    /** Whether a fresh variant of this Examiner task is still being generated (W5). */
    boolean existsByVariantOfTaskIdAndStatusIn(UUID taskId, java.util.Collection<TaskGenerationStatus> statuses);

    /** The request that created the task (not one of its variants). */
    Optional<GenerationRequest> findFirstByTaskIdAndVariantOfTaskIdIsNullOrderByCreatedAt(UUID taskId);
}
