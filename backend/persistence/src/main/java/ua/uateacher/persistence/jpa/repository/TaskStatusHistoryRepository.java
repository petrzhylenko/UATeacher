package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.TaskStatusHistory;

/** Append-only (W1): insert and read; the database rejects UPDATE and DELETE. */
public interface TaskStatusHistoryRepository
        extends JpaRepository<TaskStatusHistory, UUID>, WithInsert<TaskStatusHistory> {
    List<TaskStatusHistory> findByTaskIdOrderByOccurredAt(UUID taskId);
}
