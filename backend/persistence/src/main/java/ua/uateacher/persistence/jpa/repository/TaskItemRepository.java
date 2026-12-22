package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.TaskItem;

public interface TaskItemRepository extends JpaRepository<TaskItem, UUID>, WithInsert<TaskItem> {
    List<TaskItem> findByTaskIdAndVariantNoOrderByOrdinal(UUID taskId, int variantNo);

    /** Item counts of the first variant, as {@code [taskId, count]} rows. */
    @Query("""
            select i.taskId, count(i) from TaskItem i
            where i.taskId in :taskIds and i.variantNo = 1 group by i.taskId
            """)
    List<Object[]> countByTask(Collection<UUID> taskIds);
}
