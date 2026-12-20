package ua.uateacher.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Household;

public interface HouseholdRepository extends JpaRepository<Household, UUID> {}
