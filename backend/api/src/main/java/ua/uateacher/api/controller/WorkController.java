package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.WorkApi;
import ua.uateacher.contract.model.ParentTaskDetailResponse;
import ua.uateacher.contract.model.TaskGenerationRequest;
import ua.uateacher.contract.model.TaskGenerationResponse;
import ua.uateacher.contract.model.TaskSummaryResponse;
import ua.uateacher.service.EvaluationService;
import ua.uateacher.service.TaskGenerationService;
import ua.uateacher.service.TaskQueryService;

@RestController
@RequiredArgsConstructor
public class WorkController implements WorkApi {
    private final TaskGenerationService generation;
    private final EvaluationService evaluations;
    private final TaskQueryService queries;

    @Override
    public TaskGenerationResponse requestTaskGeneration(UUID id, TaskGenerationRequest request) {
        return generation.request(id, request);
    }

    @Override
    public List<TaskGenerationResponse> listTaskGenerations(UUID id) {
        return generation.list(id);
    }

    @Override
    public TaskGenerationResponse getTaskGeneration(UUID id) {
        return generation.get(id);
    }

    @Override
    public List<TaskSummaryResponse> listStudentTasks(UUID id) {
        return queries.studentTasks(id);
    }

    @Override
    public ParentTaskDetailResponse getTask(UUID id) {
        return queries.task(id);
    }

    @Override
    public void retryEvaluation(UUID id) {
        evaluations.retry(id);
    }
}
