package ua.uateacher.api.listener;

import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.EvaluationOutcome;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.TaskEvaluationService;

/** Consumes {@code assessment.evaluation.completed} for task attempts: the task moves by the outcome (T-08.4.3). */
@Component
@RequiredArgsConstructor
@Slf4j
public class EvaluationOutcomeListener {
    private final TaskEvaluationService evaluations;

    @RabbitListener(queues = Topology.WORK_EVALUATION_QUEUE)
    public void onEvaluationCompleted(IntegrationMessage message) {
        if (Objects.isNull(message.payloadId("taskId")) || Objects.isNull(message.payloadId("attemptId"))) {
            log.debug("Evaluation event {} without a task attempt (diagnostic): skipped", message.id());
            return;
        }
        var evaluated = new TaskEvaluationService.Evaluated(
                message.payloadId("evaluationId"),
                message.payloadId("taskId"),
                message.payloadId("attemptId"),
                EvaluationOutcome.valueOf(String.valueOf(message.payload().get("outcome"))),
                message.payloadId("supersedesEvaluationId"));
        log.info(
                "Event {} {} received: evaluation {} of task {} is {}",
                message.id(),
                message.type(),
                evaluated.evaluationId(),
                evaluated.taskId(),
                evaluated.outcome());
        MessageContext.runAs(message, () -> evaluations.onEvaluated(message.id(), evaluated));
    }
}
