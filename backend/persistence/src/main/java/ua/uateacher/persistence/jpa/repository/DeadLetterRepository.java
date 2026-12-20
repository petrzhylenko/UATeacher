package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.common.domain.DeadLetterStatus;
import ua.uateacher.persistence.jpa.entity.DeadLetter;

public interface DeadLetterRepository extends JpaRepository<DeadLetter, UUID>, WithInsert<DeadLetter> {
    List<DeadLetter> findTop200ByOrderByReceivedAtDesc();

    List<DeadLetter> findTop200ByStatusOrderByReceivedAtDesc(DeadLetterStatus status);
}
