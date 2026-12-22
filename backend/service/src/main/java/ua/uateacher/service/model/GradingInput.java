package ua.uateacher.service.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.common.domain.Scoring;

/** Everything an evaluation needs, read in one transaction and used outside it (model calls are slow). */
public record GradingInput(
        UUID evaluationId,
        UUID householdId,
        UUID studentId,
        UUID taskId,
        UUID attemptId,
        UUID subjectId,
        String subjectName,
        int grade,
        int difficulty,
        String taskType,
        String taskTitle,
        String instructions,
        List<Item> items,
        List<Criterion> criteria,
        List<Scoring.Band> bands,
        BigDecimal passThreshold,
        Map<String, String> errorCodes,
        List<UUID> competencyIds,
        List<String> studentNames,
        BigDecimal independence) {

    public record Item(
            UUID id,
            int ordinal,
            ItemType type,
            CheckMode checkMode,
            JsonNode prompt,
            JsonNode answerKey,
            BigDecimal maxPoints,
            String[] criterionCodes,
            JsonNode response) {
        /** The written answer of a FREE_TEXT item, or empty. */
        public String text() {
            return response == null ? "" : response.path("text").asString("");
        }

        /** Model-facing ref, e.g. Q2. */
        public String ref() {
            return "Q" + ordinal;
        }
    }

    public record Criterion(UUID id, String code, BigDecimal maxPoints, BigDecimal passMinPoints, String scoringMode) {}
}
