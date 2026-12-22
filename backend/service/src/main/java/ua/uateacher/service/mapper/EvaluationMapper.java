package ua.uateacher.service.mapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.mapstruct.Mapper;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.EvaluationStatus;
import ua.uateacher.common.domain.ScoringMode;
import ua.uateacher.contract.model.CriterionScoreResponse;
import ua.uateacher.contract.model.EvaluationErrorResponse;
import ua.uateacher.contract.model.ItemScoreResponse;
import ua.uateacher.contract.model.ParentEvaluationResponse;
import ua.uateacher.contract.student.model.EvaluatedItem;
import ua.uateacher.contract.student.model.StudentEvaluationError;
import ua.uateacher.contract.student.model.StudentEvaluationResponse;
import ua.uateacher.persistence.jpa.entity.Evaluation;
import ua.uateacher.persistence.jpa.entity.EvaluationCriterionScore;
import ua.uateacher.persistence.jpa.entity.EvaluationError;

/**
 * Evaluations for the student (scores per item, never answer keys or the model's justifications) and for the parent
 * (criteria, justifications, evidence quotes, confidence, recheck).
 */
@Mapper
public interface EvaluationMapper {
    default StudentEvaluationResponse pendingForStudent(UUID attemptId) {
        return new StudentEvaluationResponse(
                attemptId, EvaluationStatus.PENDING, null, null, null, null, null, List.of(), List.of());
    }

    default StudentEvaluationResponse forStudent(Evaluation e, List<EvaluationError> errors) {
        boolean completed = e.getStatus() == EvaluationStatus.COMPLETED;
        return new StudentEvaluationResponse(
                e.getTaskAttemptId(),
                e.getStatus(),
                e.getTotalScore(),
                e.getGrade12(),
                e.getOutcome(),
                completed ? e.getExplanationUk() : null,
                completed ? e.getRecommendedNextAction() : null,
                completed ? studentItems(e.getItemResults()) : List.of(),
                completed
                        ? errors.stream()
                                .map(x -> new StudentEvaluationError(
                                        x.getTaskItemId(),
                                        x.getCode().getNameUk(),
                                        x.getQuote(),
                                        x.getCorrection(),
                                        x.getExplanationUk()))
                                .toList()
                        : List.of());
    }

    default ParentEvaluationResponse forParent(
            Evaluation e, List<EvaluationCriterionScore> scores, List<EvaluationError> errors, boolean retryable) {
        return new ParentEvaluationResponse(
                e.getId(),
                e.getKind(),
                e.getStatus(),
                e.getTotalScore(),
                e.getGrade12(),
                e.getOutcome(),
                e.getConfidence(),
                e.isRechecked(),
                e.getSampleCount(),
                e.getSampleSpread(),
                e.getFailureCode(),
                e.getExplanationUk(),
                e.getRecommendedNextAction(),
                e.getDemonstratesUnderstanding(),
                e.getPromptVersion(),
                e.getStartedAt(),
                e.getCompletedAt(),
                scores.stream()
                        .map(s -> new CriterionScoreResponse(
                                s.getCriterion().getCode(),
                                s.getCriterion().getNameUk(),
                                s.getPoints(),
                                s.getMaxPoints(),
                                s.getSource()))
                        .toList(),
                parentItems(e.getItemResults()),
                errors.stream()
                        .map(x -> new EvaluationErrorResponse(
                                x.getTaskItemId(),
                                x.getErrorCode(),
                                x.getCode().getNameUk(),
                                x.getQuote(),
                                x.getCorrection(),
                                x.getExplanationUk(),
                                x.getSeverity()))
                        .toList(),
                retryable);
    }

    private static List<EvaluatedItem> studentItems(JsonNode results) {
        List<EvaluatedItem> out = new ArrayList<>();
        for (JsonNode r : results) {
            BigDecimal points = r.path("points").decimalValue();
            BigDecimal max = r.path("maxPoints").decimalValue();
            out.add(new EvaluatedItem(
                    UUID.fromString(r.path("itemId").asString()), points, max, points.compareTo(max) >= 0));
        }
        return out;
    }

    private static List<ItemScoreResponse> parentItems(JsonNode results) {
        List<ItemScoreResponse> out = new ArrayList<>();
        for (JsonNode r : results) {
            List<String> quotes = new ArrayList<>();
            r.path("evidenceQuotes").forEach(q -> quotes.add(q.asString()));
            out.add(new ItemScoreResponse(
                    UUID.fromString(r.path("itemId").asString()),
                    r.path("points").decimalValue(),
                    r.path("maxPoints").decimalValue(),
                    ScoringMode.valueOf(r.path("source").asString()),
                    r.has("justification") ? r.path("justification").asString() : null,
                    quotes));
        }
        return out;
    }
}
