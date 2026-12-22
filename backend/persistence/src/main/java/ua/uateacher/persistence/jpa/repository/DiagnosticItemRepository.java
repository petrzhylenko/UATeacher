package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.DiagnosticItem;

public interface DiagnosticItemRepository extends JpaRepository<DiagnosticItem, UUID> {
    List<DiagnosticItem> findBySessionIdOrderByOrdinal(UUID sessionId);

    List<DiagnosticItem> findBySessionIdInOrderByOrdinal(Collection<UUID> sessionIds);

    Optional<DiagnosticItem> findBySessionIdAndAnsweredAtIsNull(UUID sessionId);
}
