package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.student.model.BoardResponse;
import ua.uateacher.contract.student.model.StudentTaskResponse;
import ua.uateacher.contract.student.model.TaskCardResponse;

/** The signed-in student's boards and tasks (ARCH-06 §5); never answer keys. */
public interface StudentWorkService {
    List<BoardResponse> boards();

    List<TaskCardResponse> boardTasks(UUID boardId);

    StudentTaskResponse task(UUID taskId);
}
