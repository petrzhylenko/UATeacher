package ua.uateacher.service.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.common.exception.DomainException;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.persistence.jpa.entity.TaskItem;

class AnswerValidatorTest {
    private static final JsonMapper JSON = JsonMapper.shared();
    private final AnswerValidator validator = new AnswerValidator();

    private static TaskItem item(ItemType type, String prompt) {
        return TaskItem.builder().itemType(type).prompt(JSON.readTree(prompt)).build();
    }

    private static ItemAnswer answer(
            List<Integer> selected, List<Integer> order, List<String> blanks, BigDecimal number, String text) {
        return new ItemAnswer(selected, order, blanks, number, text);
    }

    private String code(TaskItem item, ItemAnswer a) {
        DomainException e = catchThrowableOfType(DomainException.class, () -> validator.normalize(item, a));
        assertThat(e).isNotNull();
        return e.violations().getFirst().field() + ":"
                + e.violations().getFirst().code();
    }

    @Test
    void choiceAnswersAreCheckedAgainstTheOptions() {
        TaskItem single = item(ItemType.SINGLE_CHOICE, "{\"text\":\"?\",\"options\":[\"a\",\"b\",\"c\"]}");
        TaskItem multi = item(ItemType.MULTI_CHOICE, "{\"text\":\"?\",\"options\":[\"a\",\"b\",\"c\"]}");
        assertThat(validator
                        .normalize(single, answer(List.of(2), null, null, null, null))
                        .toString())
                .isEqualTo("{\"selectedOptions\":[2]}");
        assertThat(validator
                        .normalize(multi, answer(List.of(2, 0), null, null, null, null))
                        .toString())
                .isEqualTo("{\"selectedOptions\":[0,2]}");
        assertThat(code(single, answer(List.of(0, 1), null, null, null, null))).isEqualTo("selectedOptions:ONE_ONLY");
        assertThat(code(multi, answer(List.of(1, 1), null, null, null, null))).isEqualTo("selectedOptions:DUPLICATE");
        assertThat(code(multi, answer(List.of(3), null, null, null, null))).isEqualTo("selectedOptions:OUT_OF_RANGE");
        assertThat(code(single, answer(null, null, null, null, "a"))).isEqualTo("text:NOT_FOR_ITEM_TYPE");
        assertThat(validator.normalize(single, answer(List.of(), null, null, null, null)))
                .isNull();
    }

    @Test
    void orderingNeedsAPermutation() {
        TaskItem ordering = item(ItemType.ORDERING, "{\"text\":\"?\",\"options\":[\"x\",\"y\",\"z\"]}");
        assertThat(validator
                        .normalize(ordering, answer(null, List.of(2, 0, 1), null, null, null))
                        .toString())
                .isEqualTo("{\"order\":[2,0,1]}");
        assertThat(code(ordering, answer(null, List.of(0, 0, 1), null, null, null)))
                .isEqualTo("order:NOT_A_PERMUTATION");
        assertThat(code(ordering, answer(null, List.of(0, 1), null, null, null)))
                .isEqualTo("order:NOT_A_PERMUTATION");
    }

    @Test
    void blanksNumbersAndTextAreNormalized() {
        TaskItem blank = item(ItemType.FILL_BLANK, "{\"text\":\"___ і ___\",\"blanks\":2}");
        assertThat(validator
                        .normalize(blank, answer(null, null, List.of(" ліс ", "поле"), null, null))
                        .toString())
                .isEqualTo("{\"blanks\":[\"ліс\",\"поле\"]}");
        assertThat(validator.normalize(blank, answer(null, null, List.of(" ", ""), null, null)))
                .isNull();
        assertThat(code(blank, answer(null, null, List.of("ліс"), null, null))).isEqualTo("blanks:BLANK_COUNT");

        TaskItem numeric = item(ItemType.NUMERIC, "{\"text\":\"?\"}");
        assertThat(validator
                        .normalize(numeric, answer(null, null, null, new BigDecimal("2.5"), null))
                        .path("number")
                        .asDouble())
                .isEqualTo(2.5);

        TaskItem free = item(ItemType.FREE_TEXT, "{\"text\":\"?\"}");
        assertThat(validator
                        .normalize(free, answer(null, null, null, null, "  Відповідь. "))
                        .toString())
                .isEqualTo("{\"text\":\"Відповідь.\"}");
        assertThat(code(free, answer(null, null, null, null, "я".repeat(AnswerValidator.MAX_TEXT + 1))))
                .isEqualTo("text:TOO_LONG");
        assertThat(code(free, answer(null, null, null, BigDecimal.ONE, null))).isEqualTo("number:NOT_FOR_ITEM_TYPE");
    }
}
