package ua.uateacher.messaging.producer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Task events of ARCH-07 §7; payloads carry ids and codes only, never names (D-47). */
@Component
@RequiredArgsConstructor
public class TaskEventProducer {
    private final OutboxPublisher outbox;

    /** A task facts snapshot for {@code work.task.created}. */
    public record Created(
            UUID taskId,
            int aggregateVersion,
            UUID studentId,
            UUID boardId,
            String subjectCode,
            String taskType,
            String mode,
            String origin,
            List<UUID> competencyIds,
            int difficulty,
            int estimatedMinutes) {}

    public void created(Created c) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("taskId", c.taskId().toString());
        payload.put("studentId", c.studentId().toString());
        payload.put("boardId", c.boardId().toString());
        payload.put("subjectCode", c.subjectCode());
        payload.put("taskType", c.taskType());
        payload.put("mode", c.mode());
        payload.put("origin", c.origin());
        payload.put(
                "competencyIds", c.competencyIds().stream().map(UUID::toString).toList());
        payload.put("difficulty", c.difficulty());
        payload.put("estimatedMinutes", c.estimatedMinutes());
        outbox.event(MessageTypes.TASK_CREATED, "LearningTask", c.taskId(), c.aggregateVersion(), payload);
    }

    public void statusChanged(
            UUID taskId,
            int aggregateVersion,
            UUID studentId,
            String subjectCode,
            String from,
            String to,
            String reason,
            UUID attemptId) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("taskId", taskId.toString());
        payload.put("studentId", studentId.toString());
        payload.put("subjectCode", subjectCode);
        payload.put("from", from);
        payload.put("to", to);
        payload.put("reason", reason);
        if (Objects.nonNull(attemptId)) payload.put("attemptId", attemptId.toString());
        outbox.event(MessageTypes.TASK_STATUS_CHANGED, "LearningTask", taskId, aggregateVersion, payload);
    }

    /** {@code work.task.submitted}: assessment runs the evaluation pipeline. */
    public void submitted(
            UUID taskId,
            int aggregateVersion,
            UUID attemptId,
            int attemptNo,
            UUID studentId,
            String mode,
            String taskType) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("taskId", taskId.toString());
        payload.put("attemptId", attemptId.toString());
        payload.put("attemptNo", attemptNo);
        payload.put("studentId", studentId.toString());
        payload.put("mode", mode);
        payload.put("taskType", taskType);
        outbox.event(MessageTypes.TASK_SUBMITTED, "LearningTask", taskId, aggregateVersion, payload);
    }
}
