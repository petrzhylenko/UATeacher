package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.SubjectBoard;

public interface SubjectBoardRepository extends JpaRepository<SubjectBoard, UUID>, WithInsert<SubjectBoard> {
    Optional<SubjectBoard> findByStudentIdAndSubjectId(UUID studentId, UUID subjectId);

    Optional<SubjectBoard> findByIdAndStudentId(UUID id, UUID studentId);

    @Query("""
            select b from SubjectBoard b join fetch b.subject
            where b.studentId = :studentId order by b.subject.nameUk
            """)
    List<SubjectBoard> findByStudent(UUID studentId);
}
