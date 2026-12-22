package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.common.domain.AttemptStatus;
import ua.uateacher.common.domain.BoardStatus;
import ua.uateacher.common.domain.TaskStateMachine;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.student.model.BoardCounts;
import ua.uateacher.contract.student.model.BoardResponse;
import ua.uateacher.contract.student.model.StudentTaskResponse;
import ua.uateacher.contract.student.model.TaskCardResponse;
import ua.uateacher.contract.student.model.TaskMaterialRef;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.SubjectBoard;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.SubjectBoardRepository;
import ua.uateacher.persistence.jpa.repository.TaskAttemptRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.service.StudentWorkService;
import ua.uateacher.service.TaskGenerationService;
import ua.uateacher.service.mapper.WorkMapper;
import ua.uateacher.service.support.TaskDeadlines;

/**
 * The student sees board columns from TO_DO on: a BACKLOG task is not scheduled yet and its content may still
 * change, a cancelled one is gone. Both answer 404, like another student's task.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StudentWorkServiceImpl implements StudentWorkService {
    static final Set<TaskStatus> VISIBLE = EnumSet.of(
            TaskStatus.TO_DO,
            TaskStatus.IN_PROGRESS,
            TaskStatus.REVIEW,
            TaskStatus.REWORK,
            TaskStatus.DONE,
            TaskStatus.BLOCKED);

    private final SubjectBoardRepository boards;
    private final LearningTaskRepository tasks;
    private final TaskItemRepository items;
    private final LearningMaterialRepository materials;
    private final TaskGenerationService generation;
    private final Clock clock;
    private final TaskAttemptRepository attempts;
    private final WorkMapper mapper;

    @Override
    public List<BoardResponse> boards() {
        UUID studentId = studentId();
        Map<UUID, Map<TaskStatus, Integer>> counts = new HashMap<>();
        for (Object[] row : tasks.countByBoardAndStatus(studentId))
            counts.computeIfAbsent((UUID) row[0], k -> new EnumMap<>(TaskStatus.class))
                    .put((TaskStatus) row[1], ((Number) row[2]).intValue());
        List<BoardResponse> out = new ArrayList<>();
        for (SubjectBoard b : boards.findByStudent(studentId)) {
            Map<TaskStatus, Integer> c = counts.getOrDefault(b.getId(), Map.of());
            out.add(new BoardResponse(
                    b.getId(),
                    b.getSubject().getCode(),
                    b.getSubject().getNameUk(),
                    b.getStatus() == BoardStatus.READ_ONLY,
                    new BoardCounts(
                            c.getOrDefault(TaskStatus.TO_DO, 0),
                            c.getOrDefault(TaskStatus.IN_PROGRESS, 0),
                            c.getOrDefault(TaskStatus.REVIEW, 0),
                            c.getOrDefault(TaskStatus.REWORK, 0),
                            c.getOrDefault(TaskStatus.DONE, 0),
                            c.getOrDefault(TaskStatus.BLOCKED, 0))));
        }
        return out;
    }

    @Override
    public List<TaskCardResponse> boardTasks(UUID boardId) {
        boards.findByIdAndStudentId(boardId, studentId()).orElseThrow(() -> notFound("Board"));
        List<LearningTask> list = tasks.findOnBoard(boardId, VISIBLE);
        Instant now = clock.instant();
        Map<UUID, Integer> counts = TaskQueryServiceImpl.itemCounts(items, list);
        return list.stream()
                .map(t -> mapper.card(t, counts.getOrDefault(t.getId(), 0), TaskDeadlines.overdue(t, now)))
                .toList();
    }

    @Override
    public StudentTaskResponse task(UUID taskId) {
        LearningTask t = tasks.findByIdAndStudentId(taskId, studentId())
                .filter(x -> VISIBLE.contains(x.getStatus()))
                .orElseThrow(() -> notFound("LearningTask"));
        TaskAttempt draft = t.getStatus() == TaskStatus.IN_PROGRESS
                ? attempts.findByTaskIdAndStatus(t.getId(), AttemptStatus.DRAFT).orElse(null)
                : null;
        // the open attempt's variant, else the one the next attempt gets (W5)
        int variantNo = java.util.Objects.nonNull(draft) ? draft.getVariantNo() : items.latestVariantNo(t.getId());
        List<TaskItem> taskItems = items.findByTaskIdAndVariantNoOrderByOrdinal(t.getId(), variantNo);
        List<TaskMaterialRef> refs = materials.findAllById(t.getMaterialIds()).stream()
                .sorted(Comparator.comparingInt(LearningMaterial::getOrdinal))
                .map(m -> new TaskMaterialRef(m.getId(), m.getKind().name(), m.getTitle(), m.getLabel()))
                .toList();
        UUID currentAttempt = java.util.Objects.nonNull(draft) ? draft.getId() : null;
        boolean variantPending = TaskStateMachine.allowed(t.getStatus(), TaskStatus.IN_PROGRESS, ActorType.STUDENT)
                && AttemptServiceImpl.awaitsVariant(t, items, attempts, generation);
        List<StudentTaskResponse.AllowedActionsEnum> actions = new ArrayList<>();
        if (TaskStateMachine.allowed(t.getStatus(), TaskStatus.IN_PROGRESS, ActorType.STUDENT) && !variantPending)
            actions.add(StudentTaskResponse.AllowedActionsEnum.START);
        if (java.util.Objects.nonNull(currentAttempt)) actions.add(StudentTaskResponse.AllowedActionsEnum.CONTINUE);
        return new StudentTaskResponse(
                mapper.card(t, taskItems.size(), TaskDeadlines.overdue(t, clock.instant())),
                t.getBoardId(),
                t.getBoard().getSubject().getNameUk(),
                t.getDescriptionUk(),
                t.getInstructionsUk(),
                t.getLearningObjectives().values(),
                mapper.studentItems(taskItems),
                refs,
                currentAttempt,
                actions,
                variantPending);
    }

    private static UUID studentId() {
        return RequestContext.actor().uuid();
    }
}
