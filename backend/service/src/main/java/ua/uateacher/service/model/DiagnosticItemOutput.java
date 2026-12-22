package ua.uateacher.service.model;

import java.util.List;
import java.util.Objects;

/** The model's output for {@code generate-diagnostic-item} v1 ({@code ai/diagnostic-item.v1.schema.json}). */
public record DiagnosticItemOutput(Item item) {
    public record Item(
            String type,
            String text,
            List<String> options,
            List<Integer> correctOptions,
            List<List<String>> blankAnswers,
            Double numericAnswer,
            double tolerance) {
        public Item {
            options = Objects.requireNonNullElse(options, List.of());
            correctOptions = Objects.requireNonNullElse(correctOptions, List.of());
            blankAnswers = Objects.requireNonNullElse(blankAnswers, List.of());
        }

        /** As a task item (one point, no refs), so the task validator and stored shape apply unchanged. */
        public GeneratedTaskOutput.Item asTaskItem() {
            return new GeneratedTaskOutput.Item(
                    type, text, options, correctOptions, blankAnswers, numericAnswer, tolerance, "", 1, List.of(), "");
        }
    }
}
