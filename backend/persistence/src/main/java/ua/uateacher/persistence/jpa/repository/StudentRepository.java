package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Student;

public interface StudentRepository extends JpaRepository<Student, UUID>, WithInsert<Student> {
    boolean existsByHouseholdId(UUID householdId);

    Optional<Student> findByUserAccountId(UUID userAccountId);

    Optional<Student> findByIdAndHouseholdId(UUID id, UUID householdId);

    List<Student> findByHouseholdIdOrderByCreatedAt(UUID householdId);
}
