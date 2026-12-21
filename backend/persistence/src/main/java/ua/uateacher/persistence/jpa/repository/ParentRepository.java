package ua.uateacher.persistence.jpa.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Parent;

public interface ParentRepository extends JpaRepository<Parent, UUID>, WithInsert<Parent> {
    Optional<Parent> findByIdAndHouseholdId(UUID id, UUID householdId);

    Optional<Parent> findByUserAccountId(UUID userAccountId);
}
