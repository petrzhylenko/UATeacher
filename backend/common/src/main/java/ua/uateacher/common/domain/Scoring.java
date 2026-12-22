package ua.uateacher.common.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Totals, grade and outcome by code (ARCH-01 §6.2 step 4, A1). A criterion's points are its share of the item points
 * earned by the items tagged with its code; items without a code count for every criterion. The total is the sum
 * over criteria; the 12-point grade is the band that contains it; PASS needs the total at the pass threshold and
 * every per-criterion minimum.
 */
@UtilityClass
public class Scoring {
    public record ItemScore(String[] criterionCodes, BigDecimal points, BigDecimal maxPoints) {}

    public record Criterion(String code, BigDecimal maxPoints, BigDecimal passMinPoints) {}

    public record CriterionScore(String code, BigDecimal points, BigDecimal maxPoints) {}

    public record Band(int grade, BigDecimal minScore) {}

    /** @throws IllegalArgumentException if a criterion has no item to score it */
    public List<CriterionScore> criteria(List<Criterion> criteria, List<ItemScore> items) {
        List<CriterionScore> out = new ArrayList<>();
        for (Criterion c : criteria) {
            BigDecimal earned = BigDecimal.ZERO;
            BigDecimal possible = BigDecimal.ZERO;
            for (ItemScore i : items) {
                boolean counts = Objects.isNull(i.criterionCodes())
                        || i.criterionCodes().length == 0
                        || Arrays.asList(i.criterionCodes()).contains(c.code());
                if (!counts) continue;
                earned = earned.add(i.points());
                possible = possible.add(i.maxPoints());
            }
            if (possible.signum() <= 0) throw new IllegalArgumentException("no items for criterion " + c.code());
            BigDecimal points = c.maxPoints()
                    .multiply(earned)
                    .divide(possible, DeterministicGrader.SCALE, RoundingMode.DOWN)
                    .min(c.maxPoints());
            out.add(new CriterionScore(c.code(), points, c.maxPoints()));
        }
        return out;
    }

    public BigDecimal total(List<CriterionScore> scores) {
        return scores.stream()
                .map(CriterionScore::points)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(DeterministicGrader.SCALE, RoundingMode.DOWN)
                .min(BigDecimal.valueOf(100));
    }

    /** The grade of the band with the highest minimum that the total reaches. */
    public int grade(BigDecimal total, List<Band> bands) {
        return bands.stream()
                .filter(b -> total.compareTo(b.minScore()) >= 0)
                .mapToInt(Band::grade)
                .max()
                .orElseThrow(() -> new IllegalArgumentException("no band for " + total));
    }

    public EvaluationOutcome outcome(
            BigDecimal total, BigDecimal passThreshold, List<Criterion> criteria, List<CriterionScore> scores) {
        if (total.compareTo(passThreshold) < 0) return EvaluationOutcome.FAIL;
        Set<String> failed = new java.util.HashSet<>();
        for (Criterion c : criteria) {
            if (Objects.isNull(c.passMinPoints())) continue;
            scores.stream()
                    .filter(s -> s.code().equals(c.code()) && s.points().compareTo(c.passMinPoints()) < 0)
                    .forEach(s -> failed.add(s.code()));
        }
        return failed.isEmpty() ? EvaluationOutcome.PASS : EvaluationOutcome.FAIL;
    }
}
