package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.TaskItem;

public interface TaskItemRepository extends JpaRepository<TaskItem, UUID>, WithInsert<TaskItem> {
    List<TaskItem> findByTaskIdAndVariantNoOrderByOrdinal(UUID taskId, int variantNo);

    /** Every variant's items (W5), for the parent. */
    List<TaskItem> findByTaskIdOrderByVariantNoAscOrdinalAsc(UUID taskId);

    /** The newest variant of a task's items; 1 for a task with a single variant. */
    @Query("select coalesce(max(i.variantNo), 1) from TaskItem i where i.taskId = :taskId")
    int latestVariantNo(UUID taskId);

    /** Item counts of the first variant, as {@code [taskId, count]} rows. */
    @Query("""
            select i.taskId, count(i) from TaskItem i
            where i.taskId in :taskIds and i.variantNo = 1 group by i.taskId
            """)
    List<Object[]> countByTask(Collection<UUID> taskIds);
}
