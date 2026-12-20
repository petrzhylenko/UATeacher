package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.ModelInvocation;

public interface ModelInvocationRepository
        extends JpaRepository<ModelInvocation, UUID>, WithInsert<ModelInvocation> {
    List<ModelInvocation> findByRelatedEntityIdOrderByCreatedAt(UUID relatedEntityId);
}
