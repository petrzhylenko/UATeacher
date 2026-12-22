package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.StudentCompetencyHistory;

public interface StudentCompetencyHistoryRepository extends JpaRepository<StudentCompetencyHistory, UUID> {
    List<StudentCompetencyHistory> findByStudentIdAndCompetencyIdOrderByRecordedAtAsc(
            UUID studentId, UUID competencyId);
}
