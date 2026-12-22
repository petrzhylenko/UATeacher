package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.HintEvent;

public interface HintEventRepository extends JpaRepository<HintEvent, UUID>, WithInsert<HintEvent> {
    List<HintEvent> findByAttemptIdOrderByRequestedAt(UUID attemptId);

    List<HintEvent> findByAttemptIdInOrderByRequestedAt(Collection<UUID> attemptIds);

    long countByAttemptId(UUID attemptId);

    long countByAttemptIdAndTaskItemId(UUID attemptId, UUID taskItemId);

    boolean existsByAttemptId(UUID attemptId);
}
