package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.ParentAttemptResponse;
import ua.uateacher.contract.model.ParentTaskDetailResponse;
import ua.uateacher.contract.model.TaskSummaryResponse;
import ua.uateacher.persistence.jpa.entity.AttemptItemResponse;
import ua.uateacher.persistence.jpa.entity.HintEvent;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.AttemptItemResponseRepository;
import ua.uateacher.persistence.jpa.repository.HintEventRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.TaskAttemptRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.persistence.jpa.repository.TaskStatusHistoryRepository;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.EvaluationService;
import ua.uateacher.service.TaskQueryService;
import ua.uateacher.service.mapper.MaterialMapper;
import ua.uateacher.service.mapper.WorkMapper;
import ua.uateacher.service.model.CompetencyView;
import ua.uateacher.service.support.TaskDeadlines;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskQueryServiceImpl implements TaskQueryService {
    private final StudentRepository students;
    private final LearningTaskRepository tasks;
    private final TaskItemRepository items;
    private final Clock clock;
    private final HintEventRepository hints;
    private final TaskStatusHistoryRepository history;
    private final CompetencyQueryService competencies;
    private final TaskAttemptRepository attempts;
    private final AttemptItemResponseRepository responses;
    private final EvaluationService evaluations;
    private final WorkMapper mapper;
    private final MaterialMapper materialMapper;

    @Override
    public List<TaskSummaryResponse> studentTasks(UUID studentId) {
        UUID householdId = RequestContext.householdId();
        students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        List<LearningTask> list = tasks.findByStudent(householdId, studentId);
        Map<UUID, Integer> counts = itemCounts(items, list);
        Instant now = clock.instant();
        return list.stream()
                .map(t -> mapper.summary(
                        t,
                        t.getBoard().getSubject().getCode(),
                        counts.getOrDefault(t.getId(), 0),
                        TaskDeadlines.overdue(t, now)))
                .toList();
    }

    @Override
    public ParentTaskDetailResponse task(UUID taskId) {
        LearningTask t = tasks.findByIdAndHouseholdId(taskId, RequestContext.householdId())
                .orElseThrow(() -> notFound("LearningTask"));
        List<TaskItem> taskItems = items.findByTaskIdOrderByVariantNoAscOrdinalAsc(t.getId()); // every variant (W5)
        long firstVariant =
                taskItems.stream().filter(i -> i.getVariantNo() == 1).count();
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
                mapper.summary(
                        t,
                        t.getBoard().getSubject().getCode(),
                        (int) firstVariant,
                        TaskDeadlines.overdue(t, clock.instant())),
                t.getDescriptionUk(),
                t.getInstructionsUk(),
                t.getLearningObjectives().values(),
                t.getPromptVersion(),
                materialMapper.competencies(linked),
                mapper.parentItems(taskItems),
                mapper.history(history.findByTaskIdOrderByOccurredAt(t.getId())),
                attempts(t.getId()));
    }

    private List<ParentAttemptResponse> attempts(UUID taskId) {
        List<TaskAttempt> list = attempts.findByTaskIdOrderByAttemptNo(taskId);
        if (list.isEmpty()) return List.of();
        Map<UUID, List<AttemptItemResponse>> byAttempt =
                responses
                        .findByAttemptIdIn(list.stream().map(TaskAttempt::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(AttemptItemResponse::getAttemptId));
        var evaluated =
                evaluations.forParent(list.stream().map(TaskAttempt::getId).toList());
        Map<UUID, List<HintEvent>> hintsByAttempt =
                hints
                        .findByAttemptIdInOrderByRequestedAt(
                                list.stream().map(TaskAttempt::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(HintEvent::getAttemptId));
        return list.stream()
                .map(a -> mapper.parentAttempt(
                        a,
                        byAttempt.getOrDefault(a.getId(), List.of()),
                        evaluated.get(a.getId()),
                        hintsByAttempt.getOrDefault(a.getId(), List.of())))
                .toList();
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
