package ua.uateacher.messaging.producer;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Jobs for learning work. Call inside the transaction that created the request. */
@Component
@RequiredArgsConstructor
public class TaskJobProducer {
    private final OutboxPublisher outbox;

    /** Generate a task for the request ({@code work.task.generate}). */
    public void requestGeneration(UUID generationRequestId) {
        outbox.job(
                MessageTypes.TASK_GENERATE,
                "TaskGenerationRequest",
                generationRequestId,
                Map.of("generationRequestId", generationRequestId.toString()));
    }
}
