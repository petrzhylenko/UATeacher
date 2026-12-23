package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.Enrollment;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID>, WithInsert<Enrollment> {
    List<Enrollment> findByStudentId(UUID studentId);

    @Query("""
            select e from Enrollment e join fetch e.subject s
            where e.studentId = :studentId order by s.nameUk
            """)
    List<Enrollment> findWithSubject(UUID studentId);

    Optional<Enrollment> findByIdAndHouseholdId(UUID id, UUID householdId);
}
