package ua.uateacher.service.support;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.service.model.GeneratedTaskOutput.Item;

/**
 * The stored shape of a task item, prompt schema version 1. The prompt is what the student sees; the answer key is
 * kept apart and never reaches the student API.
 *
 * <pre>
 * type           prompt                     answer key
 * SINGLE_CHOICE  {text, options[]}          {correct: [i]}
 * MULTI_CHOICE   {text, options[]}          {correct: [i, ...]}
 * ORDERING       {text, options[]}          {order: [i, ...]}
 * FILL_BLANK     {text, blanks: n}          {blanks: [[accepted, ...], ...]}
 * NUMERIC        {text}                     {value, tolerance}
 * FREE_TEXT      {text}                     {referenceAnswer}
 * </pre>
 */
@UtilityClass
public class TaskItemContent {
    public static final int PROMPT_SCHEMA_VERSION = 1;
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Set<ItemType> SUPPORTED = EnumSet.of(
            ItemType.SINGLE_CHOICE,
            ItemType.MULTI_CHOICE,
            ItemType.ORDERING,
            ItemType.FILL_BLANK,
            ItemType.NUMERIC,
            ItemType.FREE_TEXT);
    private static final Pattern BLANK = Pattern.compile("_{3,}");

    /** The item type, or null when generation v1 does not support it. */
    public ItemType supportedType(String type) {
        if (Objects.isNull(type)) return null;
        try {
            ItemType t = ItemType.valueOf(type);
            return SUPPORTED.contains(t) ? t : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public CheckMode checkMode(ItemType type) {
        return type == ItemType.FREE_TEXT ? CheckMode.AI : CheckMode.DETERMINISTIC;
    }

    public JsonNode prompt(Item it) {
        ItemType type = ItemType.valueOf(it.type());
        ObjectNode p = JSON.createObjectNode();
        String text = it.text().strip();
        switch (type) {
            case SINGLE_CHOICE, MULTI_CHOICE, ORDERING -> {
                p.put("text", text);
                var options = p.putArray("options");
                it.options().forEach(o -> options.add(o.strip()));
            }
            case FILL_BLANK -> {
                p.put("text", BLANK.matcher(text).replaceAll("___"));
                p.put("blanks", it.blankAnswers().size());
            }
            default -> p.put("text", text);
        }
        return p;
    }

    public JsonNode answerKey(Item it) {
        ItemType type = ItemType.valueOf(it.type());
        ObjectNode k = JSON.createObjectNode();
        switch (type) {
            case SINGLE_CHOICE, MULTI_CHOICE -> {
                var correct = k.putArray("correct");
                it.correctOptions().stream().sorted().forEach(correct::add);
            }
            case ORDERING -> {
                var order = k.putArray("order");
                it.correctOptions().forEach(order::add);
            }
            case FILL_BLANK -> {
                var blanks = k.putArray("blanks");
                for (var accepted : it.blankAnswers()) {
                    var a = blanks.addArray();
                    accepted.stream()
                            .filter(Objects::nonNull)
                            .map(String::strip)
                            .filter(s -> !s.isEmpty())
                            .forEach(a::add);
                }
            }
            case NUMERIC -> {
                k.put("value", it.numericAnswer().doubleValue());
                k.put("tolerance", it.tolerance());
            }
            case FREE_TEXT -> k.put("referenceAnswer", it.referenceAnswer().strip());
            default -> throw new IllegalArgumentException("unsupported item type " + type);
        }
        return k;
    }
}
