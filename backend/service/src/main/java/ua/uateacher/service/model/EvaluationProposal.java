package ua.uateacher.service.model;

import java.math.BigDecimal;
import java.util.List;

/** The model's output for {@code evaluate-answer} v1, field for field ({@code ai/evaluation-proposal.v1.schema.json}). */
public record EvaluationProposal(
        List<Item> items,
        List<Error> errors,
        boolean demonstratesUnderstanding,
        double confidence,
        String recommendedNextAction,
        String feedbackUk) {
    public record Item(String itemRef, BigDecimal points, String justification, List<String> evidenceQuotes) {}

    public record Error(
            String itemRef, String code, String quote, String correction, String explanationUk, String severity) {}
}
