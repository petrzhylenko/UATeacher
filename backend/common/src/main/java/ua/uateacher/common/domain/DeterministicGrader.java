package ua.uateacher.common.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import tools.jackson.databind.JsonNode;

/**
 * Scores a key-checked item by code (S-07.2, A1). Stored shapes are those of {@code TaskItemContent}: the answer key
 * {@code {correct:[i]}}, {@code {order:[i]}}, {@code {blanks:[[accepted…]…]}}, {@code {value, tolerance}} and the
 * response {@code {selectedOptions}}, {@code {order}}, {@code {blanks}}, {@code {number}}. Choice, ordering and
 * numeric items score all or nothing; a fill-blank item scores each blank's equal share. A missing response scores 0.
 */
@UtilityClass
public class DeterministicGrader {
    public static final int SCALE = 2;

    public BigDecimal score(ItemType type, JsonNode key, JsonNode response, BigDecimal maxPoints) {
        if (Objects.isNull(response) || response.isNull() || response.isMissingNode()) return zero();
        return switch (type) {
            case SINGLE_CHOICE, MULTI_CHOICE ->
                all(ints(key.path("correct")).equals(sorted(ints(response.path("selectedOptions")))), maxPoints);
            case ORDERING -> all(ints(key.path("order")).equals(ints(response.path("order"))), maxPoints);
            case NUMERIC -> {
                JsonNode n = response.path("number");
                if (!n.isNumber()) yield zero();
                double tolerance = Math.max(0, key.path("tolerance").asDouble(0));
                // a tiny epsilon so that 0.1 + 0.2 style representations still match an exact key
                yield all(Math.abs(n.asDouble() - key.path("value").asDouble()) <= tolerance + 1e-9, maxPoints);
            }
            case FILL_BLANK -> blanks(key.path("blanks"), response.path("blanks"), maxPoints);
            default -> throw new IllegalArgumentException("not key-checked: " + type);
        };
    }

    private BigDecimal blanks(JsonNode accepted, JsonNode given, BigDecimal maxPoints) {
        int n = accepted.size();
        if (n == 0) return zero();
        int right = 0;
        for (int i = 0; i < n; i++) {
            String answer = given.path(i).asString("");
            for (JsonNode form : accepted.path(i)) {
                if (UkrainianText.sameAnswer(answer, form.asString())) {
                    right++;
                    break;
                }
            }
        }
        return maxPoints.multiply(BigDecimal.valueOf(right)).divide(BigDecimal.valueOf(n), SCALE, RoundingMode.DOWN);
    }

    private static BigDecimal all(boolean right, BigDecimal maxPoints) {
        return right ? maxPoints.setScale(SCALE, RoundingMode.DOWN) : zero();
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE);
    }

    private static List<Integer> ints(JsonNode array) {
        List<Integer> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asInt()));
        return out;
    }

    private static List<Integer> sorted(List<Integer> l) {
        return l.stream().sorted().toList();
    }
}
