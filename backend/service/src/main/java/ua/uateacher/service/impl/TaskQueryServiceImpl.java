package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.ParentTaskDetailResponse;
import ua.uateacher.contract.model.TaskSummaryResponse;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.persistence.jpa.repository.TaskStatusHistoryRepository;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.TaskQueryService;
import ua.uateacher.service.mapper.MaterialMapper;
import ua.uateacher.service.mapper.WorkMapper;
import ua.uateacher.service.model.CompetencyView;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskQueryServiceImpl implements TaskQueryService {
    private final StudentRepository students;
    private final LearningTaskRepository tasks;
    private final TaskItemRepository items;
    private final TaskStatusHistoryRepository history;
    private final CompetencyQueryService competencies;
    private final WorkMapper mapper;
    private final MaterialMapper materialMapper;

    @Override
    public List<TaskSummaryResponse> studentTasks(UUID studentId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        List<LearningTask> list = tasks.findByStudent(householdId, studentId);
        Map<UUID, Integer> counts = itemCounts(items, list);
        return list.stream()
                .map(t -> mapper.summary(t, t.getBoard().getSubject().getCode(), counts.getOrDefault(t.getId(), 0)))
                .toList();
    }

    @Override
    public ParentTaskDetailResponse task(UUID taskId) {
        LearningTask t = tasks.findByIdAndHouseholdId(taskId, RequestContext.householdId())
                .orElseThrow(() -> notFound("LearningTask"));
        List<TaskItem> taskItems = items.findByTaskIdAndVariantNoOrderByOrdinal(t.getId(), 1);
        List<CompetencyView> linked =
                competencies
                        .byIds(t.getCompetencies().stream()
                                .map(TaskCompetencyRef::getCompetencyId)
                                .toList())
                        .values()
                        .stream()
                        .sorted(Comparator.comparing(CompetencyView::code))
                        .toList();
        return new ParentTaskDetailResponse(
                mapper.summary(t, t.getBoard().getSubject().getCode(), taskItems.size()),
                t.getDescriptionUk(),
                t.getInstructionsUk(),
                t.getLearningObjectives().values(),
                t.getPromptVersion(),
                materialMapper.competencies(linked),
                mapper.parentItems(taskItems),
                mapper.history(history.findByTaskIdOrderByOccurredAt(t.getId())));
    }

    static Map<UUID, Integer> itemCounts(TaskItemRepository items, List<LearningTask> list) {
        Map<UUID, Integer> counts = new HashMap<>();
        if (list.isEmpty()) return counts;
        for (Object[] row :
                items.countByTask(list.stream().map(LearningTask::getId).toList()))
            counts.put((UUID) row[0], ((Number) row[1]).intValue());
        return counts;
    }
}
