package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.student.api.StudentWorkApi;
import ua.uateacher.contract.student.model.AttemptResponse;
import ua.uateacher.contract.student.model.AttemptSummary;
import ua.uateacher.contract.student.model.BoardResponse;
import ua.uateacher.contract.student.model.HintRequest;
import ua.uateacher.contract.student.model.HintView;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.contract.student.model.ItemResponseView;
import ua.uateacher.contract.student.model.StudentEvaluationResponse;
import ua.uateacher.contract.student.model.StudentTaskResponse;
import ua.uateacher.contract.student.model.TaskCardResponse;
import ua.uateacher.service.AttemptService;
import ua.uateacher.service.EvaluationService;
import ua.uateacher.service.HintService;
import ua.uateacher.service.StudentWorkService;

@RestController
@RequiredArgsConstructor
public class StudentWorkController implements StudentWorkApi {
    private final StudentWorkService work;
    private final AttemptService attempts;
    private final HintService hints;
    private final EvaluationService evaluations;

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

    @Override
    public AttemptResponse startTask(UUID id) {
        return attempts.start(id);
    }

    @Override
    public List<AttemptSummary> listTaskAttempts(UUID id) {
        return attempts.list(id);
    }

    @Override
    public AttemptResponse getAttempt(UUID id) {
        return attempts.get(id);
    }

    @Override
    public ItemResponseView saveResponse(UUID id, UUID itemId, ItemAnswer itemAnswer) {
        return attempts.save(id, itemId, itemAnswer);
    }

    @Override
    public HintView requestHint(UUID id, HintRequest hintRequest) {
        return hints.request(id, hintRequest.itemId());
    }

    @Override
    public AttemptSummary submitAttempt(UUID id) {
        return attempts.submit(id);
    }

    @Override
    public StudentEvaluationResponse getAttemptEvaluation(UUID id) {
        return evaluations.forStudent(id);
    }
}
