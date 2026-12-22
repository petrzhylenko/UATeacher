package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.AttemptItemResponse;

public interface AttemptItemResponseRepository extends JpaRepository<AttemptItemResponse, AttemptItemResponse.Key> {
    List<AttemptItemResponse> findByAttemptId(UUID attemptId);

    List<AttemptItemResponse> findByAttemptIdIn(Collection<UUID> attemptIds);
}
