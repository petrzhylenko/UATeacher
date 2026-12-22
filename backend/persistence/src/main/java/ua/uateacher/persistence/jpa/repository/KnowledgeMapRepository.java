package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.KnowledgeMapCell;

public interface KnowledgeMapRepository extends JpaRepository<KnowledgeMapCell, KnowledgeMapCell.Key> {
    /** The student's map, optionally one subject, in curriculum order. */
    @Query("""
            select c from KnowledgeMapCell c
            where c.householdId = :householdId and c.studentId = :studentId
              and (:subjectId is null or c.subjectId = :subjectId)
            order by c.subjectId, c.nodePath, c.code
            """)
    List<KnowledgeMapCell> findMap(UUID householdId, UUID studentId, UUID subjectId);
}
