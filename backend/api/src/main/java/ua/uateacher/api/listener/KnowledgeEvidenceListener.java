package ua.uateacher.api.listener;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.KnowledgeService;

/** Consumes {@code assessment.evaluation.completed}: evidence for the knowledge module (T-06.1.2). */
@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeEvidenceListener {
    private final KnowledgeService knowledge;

    @RabbitListener(queues = Topology.KNOWLEDGE_EVALUATION_QUEUE)
    public void onEvaluationCompleted(IntegrationMessage message) {
        Map<String, Object> p = message.payload();
        List<KnowledgeService.EvidenceInput> inputs = p.get("evidenceInputs") instanceof List<?> list
                ? list.stream()
                        .filter(Map.class::isInstance)
                        .map(m -> input((Map<?, ?>) m))
                        .toList()
                : List.of();
        var event = new KnowledgeService.EvaluationCompleted(
                message.id(),
                message.payloadId("evaluationId"),
                message.payloadId("studentId"),
                Objects.toString(p.get("purpose"), null),
                message.payloadId("supersedesEvaluationId"),
                message.occurredAt(),
                p.get("evidenceInputsVersion") instanceof Number n ? n.intValue() : 1,
                inputs);
        log.info(
                "Event {} {} received: evaluation {} with {} evidence input(s)",
                message.id(),
                message.type(),
                event.evaluationId(),
                inputs.size());
        MessageContext.runAs(message, () -> knowledge.onEvaluationCompleted(event));
    }

    private static KnowledgeService.EvidenceInput input(Map<?, ?> m) {
        return new KnowledgeService.EvidenceInput(
                UUID.fromString(String.valueOf(m.get("competencyId"))),
                decimal(m.get("score")),
                m.get("difficulty") instanceof Number n ? n.intValue() : 3,
                decimal(m.get("independence")),
                Objects.toString(m.get("exerciseType"), "UNKNOWN"),
                m.get("demonstratesUnderstanding") instanceof Boolean b ? b : null);
    }

    private static BigDecimal decimal(Object v) {
        return Objects.isNull(v) ? null : new BigDecimal(v.toString());
    }
}
