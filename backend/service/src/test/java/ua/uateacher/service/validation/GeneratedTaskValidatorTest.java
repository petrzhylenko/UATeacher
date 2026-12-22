package ua.uateacher.service.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.GeneratedTaskOutput.Item;
import ua.uateacher.service.support.TaskItemContent;

/** ARCH-09 §11.3, T-08.3.2: answer keys, item types, competency refs and answer leaks. */
class GeneratedTaskValidatorTest {
    final GeneratedTaskValidator validator = new GeneratedTaskValidator();
    static final Set<String> REFS = Set.of("C1", "C2");

    static Item choice(String type, List<String> options, List<Integer> correct) {
        return new Item(
                type, "Обери правильну відповідь", options, correct, List.of(), null, 0, "", 2, List.of("C1"), "");
    }

    static Item blank(String text, List<List<String>> answers) {
        return new Item("FILL_BLANK", text, List.of(), List.of(), answers, null, 0, "", 1, List.of(), "");
    }

    static Item numeric(Double value) {
        return new Item("NUMERIC", "Скільки?", List.of(), List.of(), List.of(), value, 0, "", 1, List.of(), "");
    }

    static Item free(String text, String reference) {
        return new Item("FREE_TEXT", text, List.of(), List.of(), List.of(), null, 0, reference, 3, List.of(), "");
    }

    static GeneratedTaskOutput task(Item... items) {
        return new GeneratedTaskOutput(
                "Корінь слова", "Тренування", "Виконай завдання.", List.of(), 10, List.of(items));
    }

    @Test
    void aConsistentTaskIsAccepted() {
        var t = task(
                choice("SINGLE_CHOICE", List.of("а", "б", "в"), List.of(2)),
                choice("MULTI_CHOICE", List.of("а", "б", "в", "г"), List.of(0, 3)),
                choice("ORDERING", List.of("три", "один", "два"), List.of(1, 2, 0)),
                blank("Допиши: ___ і ___.", List.of(List.of("ліс"), List.of("сад", "Сад"))),
                numeric(4.0),
                free("Поясни своїми словами, що таке корінь.", "Це спільна частина споріднених слів."));
        assertThat(validator.validate(t, REFS)).isEmpty();
    }

    @Test
    void inconsistentKeysAreRejected() {
        var t = task(
                choice("SINGLE_CHOICE", List.of("а", "б", "в"), List.of(0, 1)),
                choice("MULTI_CHOICE", List.of("а", "б", "а", "г"), List.of(7)),
                choice("ORDERING", List.of("один", "два", "три"), List.of(0, 1, 2)),
                choice("ORDERING", List.of("один", "два"), List.of(0, 0)),
                blank("Допиши: ___.", List.of(List.of("ліс"), List.of("сад"))),
                numeric(null),
                free("Поясни.", ""));
        assertThat(validator.validate(t, REFS))
                .contains(
                        "items[0]: KEY_NEEDS_ONE_OPTION",
                        "items[1]: OPTION_DUPLICATE",
                        "items[1]: KEY_INDEX_OUT_OF_RANGE",
                        "items[2]: ORDER_ALREADY_SHOWN",
                        "items[3]: KEY_NOT_A_PERMUTATION",
                        "items[4]: BLANK_COUNT_MISMATCH",
                        "items[5]: KEY_MISSING",
                        "items[6]: REFERENCE_ANSWER_MISSING");
    }

    @Test
    void unknownTypesRefsAndLeaksAreRejected() {
        var unknownRef =
                new Item("NUMERIC", "Скільки?", List.of(), List.of(), List.of(), 3.0, 0, "", 1, List.of("C9"), "");
        var matching = new Item("MATCHING", "З'єднай", List.of(), List.of(), List.of(), null, 0, "", 1, List.of(), "");
        var t = task(
                unknownRef,
                matching,
                blank("Слово «дерево» пишемо так: ___.", List.of(List.of("дерево"))),
                free("Відповідь: корінь — спільна частина слів.", "корінь — спільна частина слів"));
        assertThat(validator.validate(t, REFS))
                .contains(
                        "items[0]: UNKNOWN_COMPETENCY_REF C9",
                        "items[1]: UNSUPPORTED_TYPE",
                        "items[2]: ANSWER_LEAK",
                        "items[3]: ANSWER_LEAK");
    }

    @Test
    void tooFewItemsAndBadTimeAreRejected() {
        var t = new GeneratedTaskOutput(" ", "", "Виконай.", List.of(), 200, List.of(numeric(1.0)));
        assertThat(validator.validate(t, REFS))
                .contains("title: BLANK", "estimatedMinutes: OUT_OF_RANGE", "items: COUNT_OUT_OF_RANGE");
    }

    @Test
    void storedShapeKeepsTheKeyApartFromThePrompt() {
        var b = blank("Допиши: _____ і ___.", List.of(List.of(" ліс "), List.of("сад")));
        assertThat(TaskItemContent.prompt(b).toString()).isEqualTo("{\"text\":\"Допиши: ___ і ___.\",\"blanks\":2}");
        assertThat(TaskItemContent.answerKey(b).toString()).isEqualTo("{\"blanks\":[[\"ліс\"],[\"сад\"]]}");
        var c = choice("MULTI_CHOICE", List.of("а", "б", "в"), List.of(2, 0));
        assertThat(TaskItemContent.prompt(c).toString()).doesNotContain("correct");
        assertThat(TaskItemContent.answerKey(c).toString()).isEqualTo("{\"correct\":[0,2]}");
    }
}
