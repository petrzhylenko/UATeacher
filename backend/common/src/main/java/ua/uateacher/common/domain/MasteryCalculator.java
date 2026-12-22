package ua.uateacher.common.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Mastery algorithm v1 (ARCH-01 §5.2): a pure, deterministic function of the ACTIVE evidence of one competency (and
 * its EQUIVALENT predecessors) and the time of computation. Constants come from the versioned {@link Params}.
 *
 * <pre>
 * q_i          = score_i × (0.5 + 0.5 × independence_i)
 * r_i          = 0.5 ^ (age_days_i / H)
 * masteryScore = Σ(w_src·w_diff·r_i·q_i) / Σ(w_src·w_diff·r_i)
 * confidence   = 1 − exp(−Σ(w_src·r_i) / 3)
 * H            starts at 14 days; ×1.6 after a success (q ≥ 0.8) on a different day than the previous success;
 *              back to 14 after a failure (q &lt; 0.5); at most 180. The first success sets no growth (no previous one).
 * retention    = 0.5 ^ (days since the last success / H)
 * </pre>
 *
 * Successes, success days, exercise types and the independent success are counted over evidence with weight &gt; 0;
 * exercise types are counted among successes. {@link Result#reasons()} says which rules keep the competency from the
 * next level, for the parent's "why" (D-106).
 */
@UtilityClass
public class MasteryCalculator {

    public record Params(
            Map<EvidenceSource, Double> sourceWeights,
            Map<Integer, Double> difficultyWeights,
            double halfLifeStartDays,
            double halfLifeGrowth,
            double halfLifeMaxDays,
            double successQ,
            double failureQ,
            double confidenceDivisor,
            double gapConfidence,
            double gapScore,
            double developingScore,
            double developingConfidence,
            double proficientScore,
            double proficientConfidence,
            double masteredScore,
            double masteredConfidence,
            int masteredMinSuccesses,
            int masteredMinSuccessDays,
            int masteredMinExerciseTypes,
            double examPassScore,
            double decayRetention,
            String zone) {}

    public record Evidence(
            EvidenceSource source,
            double score,
            int difficulty,
            double independence,
            String exerciseType,
            boolean demonstratesUnderstanding,
            Double weightOverride,
            Instant observedAt) {}

    /** A rule that keeps the competency below the next level, with the current and the needed value. */
    public record Reason(String code, double current, double needed) {}

    public record Result(
            MasteryLevel level,
            boolean decaying,
            Double masteryScore,
            Double confidence,
            Double retention,
            Double halfLifeDays,
            int successCount,
            int distinctSuccessDays,
            int distinctExerciseTypes,
            Instant lastEvidenceAt,
            Instant lastSuccessAt,
            Instant nextReviewDue,
            List<Reason> reasons) {}

    public Result calculate(List<Evidence> all, Instant now, Params p) {
        ZoneId zone = ZoneId.of(p.zone());
        List<Evidence> weighted = all.stream()
                .filter(e -> sourceWeight(e, p) > 0)
                .sorted(Comparator.comparing(Evidence::observedAt))
                .toList();
        Instant lastEvidenceAt = all.stream()
                .map(Evidence::observedAt)
                .max(Comparator.naturalOrder())
                .orElse(null);
        if (weighted.isEmpty())
            return new Result(
                    MasteryLevel.NOT_ASSESSED,
                    false,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    0,
                    lastEvidenceAt,
                    null,
                    null,
                    List.of());

        // half-life, chronologically
        double h = p.halfLifeStartDays();
        LocalDate lastSuccessDay = null;
        Instant lastSuccessAt = null;
        int successes = 0;
        Set<LocalDate> successDays = new HashSet<>();
        Set<String> successTypes = new HashSet<>();
        boolean independentSuccess = false;
        boolean understanding = false;
        for (Evidence e : weighted) {
            double q = q(e);
            LocalDate day = e.observedAt().atZone(zone).toLocalDate();
            understanding |= e.demonstratesUnderstanding();
            if (q >= p.successQ()) {
                if (Objects.nonNull(lastSuccessDay) && !day.equals(lastSuccessDay))
                    h = Math.min(h * p.halfLifeGrowth(), p.halfLifeMaxDays());
                lastSuccessDay = day;
                lastSuccessAt = e.observedAt();
                successes++;
                successDays.add(day);
                successTypes.add(e.exerciseType());
                independentSuccess |= e.independence() >= 1.0;
            } else if (q < p.failureQ()) h = p.halfLifeStartDays();
        }

        double num = 0;
        double den = 0;
        double conf = 0;
        for (Evidence e : weighted) {
            double r = Math.pow(0.5, days(e.observedAt(), now) / h);
            double w = sourceWeight(e, p) * p.difficultyWeights().getOrDefault(e.difficulty(), 1.0);
            num += w * r * q(e);
            den += w * r;
            conf += sourceWeight(e, p) * r;
        }
        double score = den > 0 ? num / den : 0;
        double confidence = 1 - Math.exp(-conf / p.confidenceDivisor());
        Double retention = Objects.isNull(lastSuccessAt) ? null : Math.pow(0.5, days(lastSuccessAt, now) / h);
        Instant nextReview =
                Objects.isNull(lastSuccessAt) ? null : lastSuccessAt.plus(Duration.ofMinutes(Math.round(h * 24 * 60)));
        Evidence latestExam = weighted.stream()
                .filter(e -> e.source() == EvidenceSource.EXAM_EVALUATION)
                .reduce((a, b) -> b)
                .orElse(null);

        List<Reason> mastered = new ArrayList<>();
        if (score < p.masteredScore()) mastered.add(new Reason("SCORE", score, p.masteredScore()));
        if (confidence < p.masteredConfidence())
            mastered.add(new Reason("CONFIDENCE", confidence, p.masteredConfidence()));
        if (successes < p.masteredMinSuccesses())
            mastered.add(new Reason("SUCCESSES", successes, p.masteredMinSuccesses()));
        if (successDays.size() < p.masteredMinSuccessDays())
            mastered.add(new Reason("SUCCESS_DAYS", successDays.size(), p.masteredMinSuccessDays()));
        if (successTypes.size() < p.masteredMinExerciseTypes())
            mastered.add(new Reason("EXERCISE_TYPES", successTypes.size(), p.masteredMinExerciseTypes()));
        if (!independentSuccess) mastered.add(new Reason("INDEPENDENT_SUCCESS", 0, 1));
        if (!understanding) mastered.add(new Reason("UNDERSTANDING", 0, 1));
        if (Objects.nonNull(latestExam) && latestExam.score() < p.examPassScore())
            mastered.add(new Reason("LATEST_EXAM", latestExam.score(), p.examPassScore()));

        MasteryLevel level;
        List<Reason> reasons;
        if (confidence >= p.gapConfidence() && score < p.gapScore()) {
            level = MasteryLevel.GAP;
            reasons = List.of(new Reason("SCORE", score, p.gapScore()));
        } else if (score < p.developingScore() || confidence < p.developingConfidence()) {
            level = MasteryLevel.DEVELOPING;
            reasons = new ArrayList<>();
            if (score < p.proficientScore()) reasons.add(new Reason("SCORE", score, p.proficientScore()));
            if (confidence < p.proficientConfidence())
                reasons.add(new Reason("CONFIDENCE", confidence, p.proficientConfidence()));
        } else if (mastered.isEmpty()) {
            level = MasteryLevel.MASTERED;
            reasons = List.of();
        } else if (confidence >= p.proficientConfidence()) {
            level = MasteryLevel.PROFICIENT;
            reasons = mastered;
        } else {
            level = MasteryLevel.DEVELOPING;
            reasons = List.of(new Reason("CONFIDENCE", confidence, p.proficientConfidence()));
        }
        boolean decaying = (level == MasteryLevel.PROFICIENT || level == MasteryLevel.MASTERED)
                && Objects.nonNull(retention)
                && retention < p.decayRetention();
        return new Result(
                level,
                decaying,
                score,
                confidence,
                retention,
                h,
                successes,
                successDays.size(),
                successTypes.size(),
                lastEvidenceAt,
                lastSuccessAt,
                nextReview,
                List.copyOf(reasons));
    }

    public double q(Evidence e) {
        return e.score() * (0.5 + 0.5 * e.independence());
    }

    private double sourceWeight(Evidence e, Params p) {
        if (Objects.nonNull(e.weightOverride())) return e.weightOverride();
        return p.sourceWeights().getOrDefault(e.source(), 0.0);
    }

    private double days(Instant from, Instant to) {
        return Math.max(0, Duration.between(from, to).toSeconds() / 86_400.0);
    }
}
