package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;

public interface CurriculumSubjectRepository
        extends JpaRepository<CurriculumSubject, UUID>, WithInsert<CurriculumSubject> {
    List<CurriculumSubject> findByCurriculumVersionId(UUID curriculumVersionId);
}
