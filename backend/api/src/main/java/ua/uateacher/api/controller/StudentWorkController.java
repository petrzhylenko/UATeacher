package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.student.api.StudentWorkApi;
import ua.uateacher.contract.student.model.BoardResponse;
import ua.uateacher.contract.student.model.StudentTaskResponse;
import ua.uateacher.contract.student.model.TaskCardResponse;
import ua.uateacher.service.StudentWorkService;

@RestController
@RequiredArgsConstructor
public class StudentWorkController implements StudentWorkApi {
    private final StudentWorkService work;

    @Override
    public List<BoardResponse> listBoards() {
        return work.boards();
    }

    @Override
    public List<TaskCardResponse> listBoardTasks(UUID id) {
        return work.boardTasks(id);
    }

    @Override
    public StudentTaskResponse getStudentTask(UUID id) {
        return work.task(id);
    }
}
