package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.MaterialStatus;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;

public interface LearningMaterialRepository
        extends JpaRepository<LearningMaterial, UUID>,
                JpaSpecificationExecutor<LearningMaterial>,
                WithInsert<LearningMaterial> {
    @Query("""
            select coalesce(max(m.ordinal), 0) + 1 from LearningMaterial m
            where m.documentVersionId = :versionId and m.parentMaterialId is null
            """)
    int nextLessonOrdinal(UUID versionId);

    /** When a newer version of the same document becomes ACTIVE, its predecessor's materials are retired. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update LearningMaterial m set m.status = ua.uateacher.common.domain.MaterialStatus.RETIRED
            where m.documentVersionId = :versionId
            """)
    int retireVersion(UUID versionId);

    /** ACTIVE lessons of the household; every filter is optional. */
    default List<LearningMaterial> lessons(UUID householdId, UUID subjectId, Integer grade, UUID versionId) {
        Specification<LearningMaterial> spec = (m, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(m.get("householdId"), householdId));
            where.add(cb.isNull(m.get("parentMaterialId")));
            where.add(cb.equal(m.get("status"), MaterialStatus.ACTIVE));
            if (Objects.nonNull(subjectId)) where.add(cb.equal(m.get("subjectId"), subjectId));
            if (Objects.nonNull(grade)) where.add(cb.equal(m.get("grade"), grade));
            if (Objects.nonNull(versionId)) where.add(cb.equal(m.get("documentVersionId"), versionId));
            return cb.and(where.toArray(Predicate[]::new));
        };
        return findAll(spec, Sort.by("documentVersionId", "ordinal"));
    }

    Optional<LearningMaterial> findByIdAndHouseholdId(UUID id, UUID householdId);

    /** ACTIVE lessons of a subject linked to a competency, in textbook order (planner task supply, P8). */
    @Query("""
            select m from LearningMaterial m join m.competencies c
            where m.householdId = :householdId and m.subjectId = :subjectId and c.id = :competencyId
              and m.kind = ua.uateacher.common.domain.MaterialKind.LESSON
              and m.status = ua.uateacher.common.domain.MaterialStatus.ACTIVE
            order by m.ordinal
            """)
    List<LearningMaterial> lessonsFor(UUID householdId, UUID subjectId, UUID competencyId);

    /**
     * ACTIVE lessons of a subject and grade with their competencies, the enrollment's textbook first, each document
     * in textbook order (planner new-material supply, T-15.2.6).
     */
    @Query("""
            select m from LearningMaterial m join fetch m.competencies join m.documentVersion v
            where m.householdId = :householdId and m.subjectId = :subjectId
              and (m.grade is null or m.grade = :grade)
              and m.kind = ua.uateacher.common.domain.MaterialKind.LESSON
              and m.status = ua.uateacher.common.domain.MaterialStatus.ACTIVE
            order by case when v.documentId = :textbookId then 0 else 1 end, v.documentId, m.ordinal
            """)
    List<LearningMaterial> lessonsInOrder(UUID householdId, UUID subjectId, int grade, UUID textbookId);

    List<LearningMaterial> findByParentMaterialIdOrderByOrdinal(UUID parentMaterialId);

    int countByParentMaterialId(UUID parentMaterialId);
}
