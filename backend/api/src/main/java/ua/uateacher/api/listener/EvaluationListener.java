package ua.uateacher.api.listener;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.EvaluationService;

/** Grades submitted attempts (T-07.4.3) and attempts the parent asked to check again. */
@Component
@RequiredArgsConstructor
@Slf4j
public class EvaluationListener {
    private final EvaluationService evaluations;

    @RabbitListener(queues = Topology.ASSESSMENT_SUBMITTED_QUEUE)
    public void onTaskSubmitted(IntegrationMessage message) {
        UUID attemptId = message.payloadId("attemptId");
        log.info("Event {} {} received for attempt {}", message.id(), message.type(), attemptId);
        MessageContext.runAs(message, () -> evaluations.onSubmitted(message.id(), attemptId));
    }

    @RabbitListener(queues = Topology.EVALUATION_RUN_QUEUE)
    public void onRunJob(IntegrationMessage message) {
        UUID attemptId = message.payloadId("attemptId");
        log.info("Job {} {} received for attempt {}", message.id(), message.type(), attemptId);
        MessageContext.runAs(message, () -> evaluations.onRunRequested(message.id(), attemptId));
    }
}
