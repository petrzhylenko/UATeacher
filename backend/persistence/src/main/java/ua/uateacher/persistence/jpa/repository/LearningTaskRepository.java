package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.persistence.jpa.entity.LearningTask;

public interface LearningTaskRepository extends JpaRepository<LearningTask, UUID>, WithInsert<LearningTask> {
    Optional<LearningTask> findByIdAndHouseholdId(UUID id, UUID householdId);

    Optional<LearningTask> findByIdAndStudentId(UUID id, UUID studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from LearningTask t where t.id = :id")
    Optional<LearningTask> findLockedById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from LearningTask t where t.id = :id and t.studentId = :studentId")
    Optional<LearningTask> findOwnedLocked(UUID id, UUID studentId);

    @Query("""
            select t from LearningTask t join fetch t.board b join fetch b.subject
            where t.boardId = :boardId and t.status in :statuses
            order by t.priority desc, t.createdAt
            """)
    List<LearningTask> findOnBoard(UUID boardId, Collection<TaskStatus> statuses);

    @Query("""
            select t from LearningTask t join fetch t.board b join fetch b.subject
            where t.householdId = :householdId and t.studentId = :studentId
            order by t.createdAt desc
            """)
    List<LearningTask> findByStudent(UUID householdId, UUID studentId);

    @Query("""
            select t.boardId, t.status, count(t) from LearningTask t
            where t.studentId = :studentId group by t.boardId, t.status
            """)
    List<Object[]> countByBoardAndStatus(UUID studentId);

    /** The student's tasks blocked for the given reason, oldest first (gating re-check, ARCH-01 §5.3). */
    @Query("""
            select t from LearningTask t
            where t.studentId = :studentId and t.status = ua.uateacher.common.domain.TaskStatus.BLOCKED
              and t.blockedReason = :reason
            order by t.createdAt
            """)
    List<LearningTask> findBlocked(UUID studentId, ua.uateacher.common.domain.BlockedReason reason);
}
