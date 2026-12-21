package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.CurriculumNode;

public interface CurriculumNodeRepository extends JpaRepository<CurriculumNode, UUID>, WithInsert<CurriculumNode> {
    List<CurriculumNode> findByCurriculumSubjectIdOrderByPath(UUID curriculumSubjectId);

    /** A node with this title under the parent; a {@code null} parent means top level (derived IS NULL). */
    Optional<CurriculumNode> findByCurriculumSubjectIdAndParentIdAndTitle(
            UUID curriculumSubjectId, UUID parentId, String title);

    default Optional<CurriculumNode> findSibling(UUID curriculumSubjectId, UUID parentId, String title) {
        return findByCurriculumSubjectIdAndParentIdAndTitle(curriculumSubjectId, parentId, title);
    }

    @Query("""
            select coalesce(max(n.ordinal), 0) + 1 from CurriculumNode n
            where n.curriculumSubjectId = :curriculumSubjectId and n.parentId is null
            """)
    int nextTopLevelOrdinal(UUID curriculumSubjectId);

    @Query("select coalesce(max(n.ordinal), 0) + 1 from CurriculumNode n where n.parentId = :parentId")
    int nextChildOrdinal(UUID parentId);

    default int nextOrdinal(UUID curriculumSubjectId, UUID parentId) {
        return Objects.isNull(parentId) ? nextTopLevelOrdinal(curriculumSubjectId) : nextChildOrdinal(parentId);
    }

    boolean existsByParentId(UUID parentId);

    /** Titles from the root down to the node. */
    @Query(value = """
            WITH RECURSIVE up AS (
              SELECT id, parent_id, title, 0 AS depth FROM curriculum.curriculum_node WHERE id = :nodeId
              UNION ALL
              SELECT n.id, n.parent_id, n.title, up.depth + 1
              FROM curriculum.curriculum_node n JOIN up ON n.id = up.parent_id)
            SELECT title FROM up ORDER BY depth DESC
            """, nativeQuery = true)
    List<String> pathTitles(UUID nodeId);
}
