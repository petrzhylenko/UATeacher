package ua.uateacher.messaging.producer;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/**
 * Assessment's events and jobs (ARCH-07, D-48). No names, answers or feedback text travel in them (D-47). Call inside
 * the transaction that stores the evaluation.
 */
@Component
@RequiredArgsConstructor
public class EvaluationEventProducer {
    public static final int EVIDENCE_INPUTS_VERSION = 2; // v2: independence from Trainer hints (D-112)

    private final OutboxPublisher outbox;

    /** One evidence input for the knowledge module. */
    public record EvidenceInput(
            UUID competencyId,
            BigDecimal score,
            int difficulty,
            BigDecimal independence,
            String exerciseType,
            Boolean demonstratesUnderstanding) {}

    public record Completed(
            UUID evaluationId,
            int aggregateVersion,
            UUID studentId,
            UUID taskId,
            UUID attemptId,
            String outcome,
            BigDecimal totalScore,
            int grade12,
            UUID supersedesEvaluationId,
            List<EvidenceInput> evidenceInputs,
            String purpose,
            UUID diagnosticSessionId) {
        /** A task attempt's evaluation. */
        public Completed(
                UUID evaluationId,
                int aggregateVersion,
                UUID studentId,
                UUID taskId,
                UUID attemptId,
                String outcome,
                BigDecimal totalScore,
                int grade12,
                UUID supersedesEvaluationId,
                List<EvidenceInput> evidenceInputs) {
            this(
                    evaluationId,
                    aggregateVersion,
                    studentId,
                    taskId,
                    attemptId,
                    outcome,
                    totalScore,
                    grade12,
                    supersedesEvaluationId,
                    evidenceInputs,
                    "TASK",
                    null);
        }
    }

    /**
     * {@code assessment.evaluation.completed}: work moves the task (purpose TASK), knowledge appends evidence (DIAGNOSTIC
     * evidence for a diagnostic item).
     */
    public void completed(Completed c) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("evaluationId", c.evaluationId().toString());
        payload.put("studentId", c.studentId().toString());
        payload.put("purpose", c.purpose());
        if (Objects.nonNull(c.taskId())) payload.put("taskId", c.taskId().toString());
        if (Objects.nonNull(c.attemptId()))
            payload.put("attemptId", c.attemptId().toString());
        if (Objects.nonNull(c.diagnosticSessionId()))
            payload.put("diagnosticSessionId", c.diagnosticSessionId().toString());
        payload.put("outcome", c.outcome());
        payload.put("totalScore", c.totalScore());
        payload.put("grade12", c.grade12());
        if (Objects.nonNull(c.supersedesEvaluationId()))
            payload.put("supersedesEvaluationId", c.supersedesEvaluationId().toString());
        payload.put(
                "evidenceInputs",
                c.evidenceInputs().stream()
                        .map(e -> {
                            Map<String, Object> m = new HashMap<>();
                            m.put("competencyId", e.competencyId().toString());
                            m.put("score", e.score());
                            m.put("difficulty", e.difficulty());
                            m.put("independence", e.independence());
                            m.put("exerciseType", e.exerciseType());
                            m.put("demonstratesUnderstanding", e.demonstratesUnderstanding());
                            return m;
                        })
                        .toList());
        payload.put("evidenceInputsVersion", EVIDENCE_INPUTS_VERSION);
        outbox.event(MessageTypes.EVALUATION_COMPLETED, "Evaluation", c.evaluationId(), c.aggregateVersion(), payload);
    }

    /** {@code assessment.evaluation.inconclusive}: parents are told (reason LOW_CONFIDENCE, SAMPLES_DISAGREE, TECHNICAL). */
    public void inconclusive(
            UUID evaluationId, int aggregateVersion, UUID studentId, UUID taskId, UUID attemptId, String reason) {
        outbox.event(
                MessageTypes.EVALUATION_INCONCLUSIVE,
                "Evaluation",
                evaluationId,
                aggregateVersion,
                Map.of(
                        "evaluationId", evaluationId.toString(),
                        "studentId", studentId.toString(),
                        "taskId", taskId.toString(),
                        "attemptId", attemptId.toString(),
                        "reason", reason));
    }

    /** {@code assessment.evaluation.run}: evaluate the attempt again. */
    public void runAgain(UUID attemptId) {
        outbox.job(MessageTypes.EVALUATION_RUN, "TaskAttempt", attemptId, Map.of("attemptId", attemptId.toString()));
    }
}
