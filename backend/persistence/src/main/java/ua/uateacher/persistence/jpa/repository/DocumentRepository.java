package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.Document;

public interface DocumentRepository extends JpaRepository<Document, UUID>, WithInsert<Document> {
    List<Document> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId);

    Optional<Document> findByIdAndHouseholdId(UUID id, UUID householdId);

    /** The household's textbooks for a subject whose grade range (if given) covers the grade. */
    @Query("""
            select d from Document d
             where d.householdId = :householdId
               and d.docType = ua.uateacher.common.domain.DocType.TEXTBOOK
               and d.subjectId = :subjectId
               and (d.gradeFrom is null or :grade between d.gradeFrom and coalesce(d.gradeTo, d.gradeFrom))
             order by d.title""")
    List<Document> findTextbooks(UUID householdId, UUID subjectId, int grade);
}
