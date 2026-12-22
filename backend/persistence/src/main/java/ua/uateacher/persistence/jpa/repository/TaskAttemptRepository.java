package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.AttemptStatus;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;

public interface TaskAttemptRepository extends JpaRepository<TaskAttempt, UUID> {
    List<TaskAttempt> findByTaskIdOrderByAttemptNo(UUID taskId);

    Optional<TaskAttempt> findByTaskIdAndStatus(UUID taskId, AttemptStatus status);

    @Query("select coalesce(max(a.attemptNo), 0) from TaskAttempt a where a.taskId = :taskId")
    int maxAttemptNo(UUID taskId);

    boolean existsByTaskIdAndVariantNo(UUID taskId, int variantNo);

    /** The attempt, if its task belongs to the student. */
    @Query("select a from TaskAttempt a join fetch a.task t where a.id = :id and t.studentId = :studentId")
    Optional<TaskAttempt> findOwned(UUID id, UUID studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from TaskAttempt a join fetch a.task t where a.id = :id and t.studentId = :studentId")
    Optional<TaskAttempt> findOwnedLocked(UUID id, UUID studentId);
}
