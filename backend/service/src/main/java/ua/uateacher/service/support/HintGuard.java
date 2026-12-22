package ua.uateacher.service.support;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import tools.jackson.databind.JsonNode;
import ua.uateacher.persistence.jpa.entity.TaskItem;

/**
 * D-65: a hint must not contain the expected answer. Checked in code against the item's key after generation, since
 * the key never reaches the hint prompt: the correct option text, an accepted blank, the number within its tolerance,
 * the options in the correct order, or a short reference answer.
 */
@UtilityClass
public class HintGuard {
    private static final int MIN_LENGTH = 2;
    private static final int MAX_REFERENCE_LENGTH = 80;
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:[.,]\\d+)?");

    public boolean reveals(TaskItem item, String hint) {
        JsonNode key = item.getAnswerKey();
        if (Objects.isNull(key) || Objects.isNull(hint)) return false;
        String text = normalize(hint);
        List<String> options = new ArrayList<>();
        item.getPrompt().path("options").forEach(o -> options.add(normalize(o.asString(""))));
        return switch (item.getItemType()) {
            case SINGLE_CHOICE, MULTI_CHOICE -> {
                for (JsonNode i : key.path("correct"))
                    if (i.asInt() < options.size() && containsPhrase(text, options.get(i.asInt()))) yield true;
                yield false;
            }
            case FILL_BLANK -> {
                for (JsonNode blank : key.path("blanks"))
                    for (JsonNode accepted : blank)
                        if (containsPhrase(text, normalize(accepted.asString("")))) yield true;
                yield false;
            }
            case NUMERIC -> numberWithin(hint, key.path("value").decimalValue(), tolerance(key));
            case ORDERING -> inOrder(text, key.path("order"), options);
            case FREE_TEXT -> {
                String reference = normalize(key.path("referenceAnswer").asString(""));
                yield reference.length() <= MAX_REFERENCE_LENGTH && containsPhrase(text, reference);
            }
            default -> false;
        };
    }

    private static BigDecimal tolerance(JsonNode key) {
        return key.has("tolerance") ? key.get("tolerance").decimalValue().abs() : BigDecimal.ZERO;
    }

    private static boolean numberWithin(String hint, BigDecimal value, BigDecimal tolerance) {
        if (Objects.isNull(value)) return false;
        Matcher m = NUMBER.matcher(hint);
        while (m.find()) {
            BigDecimal n = new BigDecimal(m.group().replace(',', '.'));
            if (n.subtract(value).abs().compareTo(tolerance) <= 0) return true;
        }
        return false;
    }

    /** All options (at least three) mentioned in the correct order. */
    private static boolean inOrder(String text, JsonNode order, List<String> options) {
        if (order.size() < 3) return false;
        int from = 0;
        for (JsonNode i : order) {
            if (i.asInt() >= options.size()) return false;
            String o = options.get(i.asInt());
            if (o.length() < MIN_LENGTH) return false;
            int at = text.indexOf(o, from);
            if (at < 0) return false;
            from = at + o.length();
        }
        return true;
    }

    private static boolean containsPhrase(String text, String phrase) {
        if (phrase.length() < MIN_LENGTH) return false;
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{N}])")
                .matcher(text)
                .find();
    }

    static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT)
                .replaceAll("[’ʼ`´]", "'")
                .replaceAll("[«»“”„\"]", "")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
