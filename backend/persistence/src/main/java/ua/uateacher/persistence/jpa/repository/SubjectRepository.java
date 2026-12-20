package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Subject;

public interface SubjectRepository extends JpaRepository<Subject, UUID> {
    List<Subject> findAllByOrderByNameUk();

    Optional<Subject> findByCode(String code);
}
