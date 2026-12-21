package ua.uateacher.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Student;

public interface StudentRepository extends JpaRepository<Student, UUID>, WithInsert<Student> {
    boolean existsByHouseholdId(UUID householdId);
}
