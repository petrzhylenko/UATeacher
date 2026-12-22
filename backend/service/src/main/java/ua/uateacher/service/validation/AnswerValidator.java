package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.persistence.jpa.entity.TaskItem;

/**
 * Checks the shape of an autosaved answer against its item (T-08.4.1) and returns what is stored: only the field of
 * the item type, e.g. {@code {"selectedOptions":[1]}}. Correctness is not judged here; that is the evaluation's job.
 * An empty answer clears the response (null).
 */
@Component
public class AnswerValidator {
    static final int MAX_TEXT = 2000;
    static final int MAX_BLANK = 200;
    private static final JsonMapper JSON = JsonMapper.shared();

    public JsonNode normalize(TaskItem item, ItemAnswer a) {
        return normalize(item.getItemType(), item.getPrompt(), a);
    }

    /** The answer shape checked against an item's type and prompt; null when the answer is empty. */
    public JsonNode normalize(ItemType type, JsonNode prompt, ItemAnswer a) {
        List<Integer> selected = Objects.requireNonNullElse(a.selectedOptions(), List.of());
        List<Integer> order = Objects.requireNonNullElse(a.order(), List.of());
        List<String> blanks = Objects.requireNonNullElse(a.blanks(), List.of());
        String text = a.text();
        boolean choice = type == ItemType.SINGLE_CHOICE || type == ItemType.MULTI_CHOICE;
        throwIfInvalid(!choice && !selected.isEmpty(), "selectedOptions", "NOT_FOR_ITEM_TYPE");
        throwIfInvalid(type != ItemType.ORDERING && !order.isEmpty(), "order", "NOT_FOR_ITEM_TYPE");
        throwIfInvalid(type != ItemType.FILL_BLANK && !blanks.isEmpty(), "blanks", "NOT_FOR_ITEM_TYPE");
        throwIfInvalid(type != ItemType.NUMERIC && Objects.nonNull(a.number()), "number", "NOT_FOR_ITEM_TYPE");
        throwIfInvalid(type != ItemType.FREE_TEXT && Objects.nonNull(text), "text", "NOT_FOR_ITEM_TYPE");

        int optionCount = prompt.path("options").size();
        ObjectNode out = JSON.createObjectNode();
        switch (type) {
            case SINGLE_CHOICE, MULTI_CHOICE -> {
                if (selected.isEmpty()) return null;
                throwIfInvalid(type == ItemType.SINGLE_CHOICE && selected.size() > 1, "selectedOptions", "ONE_ONLY");
                throwIfInvalid(new HashSet<>(selected).size() != selected.size(), "selectedOptions", "DUPLICATE");
                throwIfInvalid(
                        selected.stream().anyMatch(i -> Objects.isNull(i) || i < 0 || i >= optionCount),
                        "selectedOptions",
                        "OUT_OF_RANGE");
                var arr = out.putArray("selectedOptions");
                selected.stream().sorted().forEach(arr::add);
            }
            case ORDERING -> {
                if (order.isEmpty()) return null;
                boolean permutation = order.size() == optionCount
                        && new HashSet<>(order)
                                .equals(new HashSet<>(
                                        IntStream.range(0, optionCount).boxed().toList()));
                throwIfInvalid(!permutation, "order", "NOT_A_PERMUTATION");
                var arr = out.putArray("order");
                order.forEach(arr::add);
            }
            case FILL_BLANK -> {
                if (blanks.stream().allMatch(b -> Objects.isNull(b) || b.isBlank())) return null;
                throwIfInvalid(blanks.size() != prompt.path("blanks").asInt(), "blanks", "BLANK_COUNT");
                throwIfInvalid(
                        blanks.stream().anyMatch(b -> Objects.nonNull(b) && b.length() > MAX_BLANK),
                        "blanks",
                        "TOO_LONG");
                var arr = out.putArray("blanks");
                blanks.forEach(b -> arr.add(Objects.requireNonNullElse(b, "").strip()));
            }
            case NUMERIC -> {
                if (Objects.isNull(a.number())) return null;
                out.put("number", a.number().doubleValue()); // double: stored jsonb reads back as double
            }
            case FREE_TEXT -> {
                if (Objects.isNull(text) || text.isBlank()) return null;
                throwIfInvalid(text.length() > MAX_TEXT, "text", "TOO_LONG");
                out.put("text", text.strip());
            }
            default -> throwIfInvalid(true, "itemId", "NOT_ANSWERABLE_HERE");
        }
        return out;
    }
}
