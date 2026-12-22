package ua.uateacher.service.model;

import java.util.List;
import java.util.Objects;

/** The model's output for {@code generate-task} v1, field for field ({@code ai/generated-task.v1.schema.json}). */
public record GeneratedTaskOutput(
        String title,
        String description,
        String instructions,
        List<String> learningObjectives,
        int estimatedMinutes,
        List<Item> items) {
    public GeneratedTaskOutput {
        learningObjectives = Objects.requireNonNullElse(learningObjectives, List.of());
        items = Objects.requireNonNullElse(items, List.of());
    }

    public record Item(
            String type,
            String text,
            List<String> options,
            List<Integer> correctOptions,
            List<List<String>> blankAnswers,
            Double numericAnswer,
            double tolerance,
            String referenceAnswer,
            int points,
            List<String> competencyRefs,
            String sourceLabel) {
        public Item {
            options = Objects.requireNonNullElse(options, List.of());
            correctOptions = Objects.requireNonNullElse(correctOptions, List.of());
            blankAnswers = Objects.requireNonNullElse(blankAnswers, List.of());
            competencyRefs = Objects.requireNonNullElse(competencyRefs, List.of());
            referenceAnswer = Objects.requireNonNullElse(referenceAnswer, "");
            sourceLabel = Objects.requireNonNullElse(sourceLabel, "");
        }
    }
}
