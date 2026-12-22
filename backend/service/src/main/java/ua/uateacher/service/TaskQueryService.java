package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.ParentTaskDetailResponse;
import ua.uateacher.contract.model.TaskSummaryResponse;

/** The parent's view of tasks, with answer keys (OQ-31). */
public interface TaskQueryService {
    List<TaskSummaryResponse> studentTasks(UUID studentId);

    ParentTaskDetailResponse task(UUID taskId);
}
