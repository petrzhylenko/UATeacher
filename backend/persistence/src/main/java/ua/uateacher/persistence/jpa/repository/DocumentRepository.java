package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Document;

public interface DocumentRepository extends JpaRepository<Document, UUID>, WithInsert<Document> {
    List<Document> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId);

    Optional<Document> findByIdAndHouseholdId(UUID id, UUID householdId);
}
