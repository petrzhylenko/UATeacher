package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.EvaluationStatus;
import ua.uateacher.persistence.jpa.entity.Evaluation;

public interface EvaluationRepository extends JpaRepository<Evaluation, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Evaluation e where e.id = :id")
    Optional<Evaluation> findLockedById(UUID id);

    Optional<Evaluation> findByTaskAttemptIdAndStatus(UUID attemptId, EvaluationStatus status);

    /** The latest evaluation of each given attempt is the one to show (effective, pending or failed). */
    List<Evaluation> findByTaskAttemptIdInOrderByStartedAtDesc(Collection<UUID> attemptIds);

    Optional<Evaluation> findFirstByTaskAttemptIdOrderByStartedAtDesc(UUID attemptId);

    Optional<Evaluation> findByIdAndHouseholdId(UUID id, UUID householdId);

    List<Evaluation> findByStatus(EvaluationStatus status);
}
