package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Enrollment;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID>, WithInsert<Enrollment> {
    List<Enrollment> findByStudentId(UUID studentId);
}
