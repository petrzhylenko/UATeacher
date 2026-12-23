package ua.uateacher.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import ua.uateacher.service.model.EvaluationProposal;
import ua.uateacher.service.model.GradingInput;

/**
 * The AI part of an evaluation (ARCH-01 §6.2 steps 2, 3 and 5): proposes points for the AI-checked items with
 * answers, validates them, and applies the confidence gate with an independent multi-sample recheck. Never call it
 * inside a database transaction.
 */
public interface AnswerEvaluator {
    String PROMPT = "evaluate-answer";
    /** v2: gender-neutral feedback and justifications (D-120). */
    String PROMPT_VERSION = "v2";

    enum Verdict {
        ACCEPTED,
        LOW_CONFIDENCE,
        SAMPLES_DISAGREE
    }

    record Result(
            Verdict verdict,
            EvaluationProposal proposal,
            double confidence,
            boolean rechecked,
            int sampleCount,
            BigDecimal sampleSpread,
            List<UUID> invocationIds,
            String rawAnalysisRef) {}

    Result evaluate(GradingInput input, List<GradingInput.Item> graded);

    /** No usable proposal: the model was unavailable, refused, or kept producing invalid output. */
    @Getter
    class EvaluationFailedException extends RuntimeException {
        private final String code;
        private final List<UUID> invocationIds;

        public EvaluationFailedException(String code, String message, List<UUID> invocationIds) {
            super(message);
            this.code = code;
            this.invocationIds = List.copyOf(invocationIds);
        }
    }
}
