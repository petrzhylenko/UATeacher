package ua.uateacher.api.listener;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.TaskGenerationService;

/** Consumes {@code work.task.generate} jobs: one or two model calls, then the task is stored (S-08.3). */
@Component
@RequiredArgsConstructor
@Slf4j
public class TaskGenerationListener {
    private final TaskGenerationService generation;

    @RabbitListener(queues = Topology.TASK_GENERATE_QUEUE)
    public void onGenerateJob(IntegrationMessage message) {
        UUID requestId = message.payloadId("generationRequestId");
        log.info(
                "Job {} {} received for generation request {} (correlation {})",
                message.id(),
                message.type(),
                requestId,
                message.correlationId());
        MessageContext.runAs(message, () -> generation.run(message.id(), requestId));
    }
}
