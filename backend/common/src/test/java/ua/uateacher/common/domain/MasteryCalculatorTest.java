package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import ua.uateacher.common.domain.MasteryCalculator.Evidence;
import ua.uateacher.common.domain.MasteryCalculator.Result;

/** Every rule of ARCH-01 §5.2 (T-06.2.2) and the property tests of T-06.2.3. */
class MasteryCalculatorTest {
    static final MasteryCalculator.Params V1 = new MasteryCalculator.Params(
            Map.of(
                    EvidenceSource.EXAM_EVALUATION, 1.5,
                    EvidenceSource.TASK_EVALUATION, 1.0,
                    EvidenceSource.DIAGNOSTIC, 1.0,
                    EvidenceSource.READING, 1.0,
                    EvidenceSource.SELF_REPORT, 0.0),
            Map.of(1, 0.6, 2, 0.8, 3, 1.0, 4, 1.15, 5, 1.3),
            14,
            1.6,
            180,
            0.8,
            0.5,
            3,
            0.4,
            0.5,
            0.7,
            0.4,
            0.7,
            0.5,
            0.85,
            0.7,
            5,
            3,
            2,
            0.71,
            0.5,
            "Europe/Kyiv");
    static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    static Evidence task(double score, int daysAgo, String type) {
        return new Evidence(
                EvidenceSource.TASK_EVALUATION, score, 3, 1.0, type, false, null, NOW.minus(Duration.ofDays(daysAgo)));
    }

    static Evidence with(Evidence e, EvidenceSource s, double independence, boolean understanding) {
        return new Evidence(
                s,
                e.score(),
                e.difficulty(),
                independence,
                e.exerciseType(),
                understanding,
                e.weightOverride(),
                e.observedAt());
    }

    static Result calc(List<Evidence> e) {
        return MasteryCalculator.calculate(e, NOW, V1);
    }

    static List<String> reasons(Result r) {
        return r.reasons().stream().map(MasteryCalculator.Reason::code).toList();
    }

    /** Five successes on three days, two exercise types, independent, one with understanding. */
    static List<Evidence> masteredSet() {
        List<Evidence> e = new ArrayList<>(List.of(
                task(1.0, 6, "FILL_BLANK"),
                task(0.95, 6, "SINGLE_CHOICE"),
                task(1.0, 3, "FILL_BLANK"),
                task(0.9, 3, "SINGLE_CHOICE"),
                task(1.0, 1, "FREE_TEXT")));
        e.set(4, with(e.get(4), EvidenceSource.TASK_EVALUATION, 1.0, true));
        return e;
    }

    @Test
    void noWeightedEvidenceIsNotAssessed() {
        assertThat(calc(List.of()).level()).isEqualTo(MasteryLevel.NOT_ASSESSED);
        var self = with(task(1.0, 0, "FREE_TEXT"), EvidenceSource.SELF_REPORT, 1.0, true);
        Result r = calc(List.of(self));
        assertThat(r.level()).isEqualTo(MasteryLevel.NOT_ASSESSED);
        assertThat(r.lastEvidenceAt()).isEqualTo(self.observedAt());
    }

    @Test
    void formulasMatchTheSpec() {
        // one task today, score 0.8, independence 0.5 → q = 0.8 × 0.75 = 0.6; r = 1
        var e = new Evidence(EvidenceSource.TASK_EVALUATION, 0.8, 3, 0.5, "FILL_BLANK", false, null, NOW);
        Result r = calc(List.of(e));
        assertThat(r.masteryScore()).isCloseTo(0.6, within(1e-9));
        assertThat(r.confidence()).isCloseTo(1 - Math.exp(-1.0 / 3), within(1e-9));
        assertThat(r.halfLifeDays()).isEqualTo(14);
        assertThat(r.successCount()).isZero(); // q 0.6 < 0.8
        // difficulty weights the score: an easy failure counts less than a hard success
        var easyFail = new Evidence(EvidenceSource.TASK_EVALUATION, 0.0, 1, 1.0, "A", false, null, NOW);
        var hardWin = new Evidence(EvidenceSource.TASK_EVALUATION, 1.0, 5, 1.0, "B", false, null, NOW);
        assertThat(calc(List.of(easyFail, hardWin)).masteryScore()).isCloseTo(1.3 / 1.9, within(1e-9));
        // an exam weighs 1.5
        var exam = new Evidence(EvidenceSource.EXAM_EVALUATION, 1.0, 3, 1.0, "B", false, null, NOW);
        assertThat(calc(List.of(new Evidence(EvidenceSource.TASK_EVALUATION, 0.0, 3, 1.0, "A", false, null, NOW), exam))
                        .masteryScore())
                .isCloseTo(1.5 / 2.5, within(1e-9));
    }

    @Test
    void recencyHalvesWeightPerHalfLife() {
        // a failure 14 days ago (r = 0.5) and a success today: score = 1 / 1.5
        Result r = calc(List.of(task(0.0, 14, "A"), task(1.0, 0, "A")));
        assertThat(r.masteryScore()).isCloseTo(1 / 1.5, within(1e-9));
    }

    @Test
    void halfLifeGrowsOnSuccessesOnNewDaysAndResetsOnFailure() {
        assertThat(calc(List.of(task(1, 5, "A"), task(1, 5, "A"))).halfLifeDays())
                .isEqualTo(14); // same day
        assertThat(calc(List.of(task(1, 5, "A"), task(1, 4, "A"))).halfLifeDays())
                .isCloseTo(22.4, within(1e-9));
        assertThat(calc(List.of(task(1, 5, "A"), task(1, 4, "A"), task(1, 3, "A")))
                        .halfLifeDays())
                .isCloseTo(35.84, within(1e-9));
        assertThat(calc(List.of(task(1, 5, "A"), task(1, 4, "A"), task(0.2, 3, "A")))
                        .halfLifeDays())
                .isEqualTo(14);
        List<Evidence> many = new ArrayList<>();
        for (int d = 30; d >= 0; d--) many.add(task(1, d, "A"));
        assertThat(calc(many).halfLifeDays()).isEqualTo(180);
    }

    @Test
    void gapNeedsEnoughConfidence() {
        // one failure: confidence 0.28 < 0.4 → DEVELOPING, not GAP
        assertThat(calc(List.of(task(0.1, 0, "A"))).level()).isEqualTo(MasteryLevel.DEVELOPING);
        // two failures: confidence 0.49 ≥ 0.4, score < 0.5 → GAP
        assertThat(calc(List.of(task(0.1, 0, "A"), task(0.2, 0, "A"))).level()).isEqualTo(MasteryLevel.GAP);
    }

    @Test
    void proficientNeedsScoreAndConfidence() {
        // two perfect results today: confidence 0.49 < 0.5 → DEVELOPING with the reason
        Result two = calc(List.of(task(1, 0, "A"), task(1, 0, "A")));
        assertThat(two.level()).isEqualTo(MasteryLevel.DEVELOPING);
        assertThat(reasons(two)).containsExactly("CONFIDENCE");
        Result three = calc(List.of(task(1, 0, "A"), task(1, 0, "A"), task(1, 0, "A")));
        assertThat(three.level()).isEqualTo(MasteryLevel.PROFICIENT);
        assertThat(reasons(three))
                .contains("SUCCESSES", "SUCCESS_DAYS", "EXERCISE_TYPES", "UNDERSTANDING")
                .doesNotContain("INDEPENDENT_SUCCESS");
    }

    @Test
    void masteredNeedsEveryCondition() {
        assertThat(calc(masteredSet()).level()).isEqualTo(MasteryLevel.MASTERED);
        assertThat(calc(masteredSet()).reasons()).isEmpty();

        // only two distinct days
        List<Evidence> twoDays = new ArrayList<>(masteredSet());
        twoDays.set(4, with(task(1.0, 3, "FREE_TEXT"), EvidenceSource.TASK_EVALUATION, 1.0, true));
        assertThat(reasons(calc(twoDays))).containsExactly("SUCCESS_DAYS");

        // one exercise type
        List<Evidence> oneType = masteredSet().stream()
                .map(e -> new Evidence(
                        e.source(),
                        e.score(),
                        e.difficulty(),
                        e.independence(),
                        "FILL_BLANK",
                        e.demonstratesUnderstanding(),
                        null,
                        e.observedAt()))
                .toList();
        assertThat(reasons(calc(oneType))).containsExactly("EXERCISE_TYPES");

        // no demonstrated understanding
        List<Evidence> noWhy = masteredSet().stream()
                .map(e -> with(e, e.source(), e.independence(), false))
                .toList();
        assertThat(reasons(calc(noWhy))).containsExactly("UNDERSTANDING");

        // never fully independent (hints): q drops too, so it stays below MASTERED
        List<Evidence> hinted = masteredSet().stream()
                .map(e -> with(e, e.source(), 0.9, e.demonstratesUnderstanding()))
                .toList();
        assertThat(reasons(calc(hinted))).contains("INDEPENDENT_SUCCESS");

        // four successes only
        assertThat(reasons(calc(masteredSet().subList(1, 5)))).contains("SUCCESSES");

        // the latest exam failed
        List<Evidence> exam = new ArrayList<>(masteredSet());
        exam.add(new Evidence(EvidenceSource.EXAM_EVALUATION, 0.6, 3, 1.0, "EXAM", false, null, NOW.minusSeconds(60)));
        assertThat(reasons(calc(exam))).contains("LATEST_EXAM");
    }

    @Test
    void decayingWhenRetentionFallsBelowHalf() {
        // proficient 60 days ago (H = 14 → retention ≈ 0.05)
        Result old = calc(List.of(task(1, 60, "A"), task(1, 60, "A"), task(1, 60, "A")));
        assertThat(old.level()).isIn(MasteryLevel.DEVELOPING, MasteryLevel.PROFICIENT);
        // six results 15 days ago: confidence 1 − exp(−6·0.476/3) ≈ 0.61, still PROFICIENT
        List<Evidence> six = new ArrayList<>();
        for (int i = 0; i < 6; i++) six.add(task(1, 15, "A"));
        Result recent = calc(six);
        assertThat(recent.level()).isEqualTo(MasteryLevel.PROFICIENT);
        assertThat(recent.retention()).isCloseTo(Math.pow(0.5, 15 / 14.0), within(1e-9));
        assertThat(recent.decaying()).isTrue();
        assertThat(recent.nextReviewDue())
                .isEqualTo(NOW.minus(Duration.ofDays(15)).plus(Duration.ofDays(14)));
        assertThat(calc(List.of(task(1, 1, "A"), task(1, 1, "A"), task(1, 1, "A")))
                        .decaying())
                .isFalse();
    }

    // ------------------------------------------------------------------ properties (T-06.2.3)

    private final Random random = new Random(20261222);

    private Evidence randomEvidence() {
        EvidenceSource[] sources = {
            EvidenceSource.TASK_EVALUATION,
            EvidenceSource.EXAM_EVALUATION,
            EvidenceSource.DIAGNOSTIC,
            EvidenceSource.READING
        };
        return new Evidence(
                sources[random.nextInt(sources.length)],
                Math.round(random.nextDouble() * 1000) / 1000.0,
                1 + random.nextInt(5),
                random.nextBoolean() ? 1.0 : Math.round(random.nextDouble() * 1000) / 1000.0,
                List.of("FILL_BLANK", "SINGLE_CHOICE", "FREE_TEXT").get(random.nextInt(3)),
                random.nextBoolean(),
                null,
                NOW.minus(Duration.ofMinutes(random.nextInt(60 * 24 * 90))));
    }

    @RepeatedTest(200)
    void oneExerciseNeverGivesMastered() {
        Evidence e = randomEvidence();
        assertThat(calc(List.of(e)).level()).isNotEqualTo(MasteryLevel.MASTERED);
        // nor any number of results on one day
        List<Evidence> sameDay = new ArrayList<>();
        for (int i = 0; i < 1 + random.nextInt(10); i++)
            sameDay.add(new Evidence(
                    EvidenceSource.TASK_EVALUATION,
                    1.0,
                    5,
                    1.0,
                    i % 2 == 0 ? "A" : "B",
                    true,
                    null,
                    NOW.minusSeconds(i)));
        assertThat(calc(sameDay).level()).isNotEqualTo(MasteryLevel.MASTERED);
    }

    @RepeatedTest(200)
    void hintsNeverRaiseQ() {
        Evidence e = randomEvidence();
        double lower = random.nextDouble() * e.independence();
        assertThat(MasteryCalculator.q(with(e, e.source(), lower, e.demonstratesUnderstanding())))
                .isLessThanOrEqualTo(MasteryCalculator.q(e));
    }

    @RepeatedTest(200)
    void selfReportsNeverChangeTheResult() {
        List<Evidence> base = new ArrayList<>();
        for (int i = 0; i < random.nextInt(8); i++) base.add(randomEvidence());
        List<Evidence> withSelf = new ArrayList<>(base);
        for (int i = 0; i < 1 + random.nextInt(4); i++)
            withSelf.add(with(randomEvidence(), EvidenceSource.SELF_REPORT, 1.0, true));
        Result a = calc(base);
        Result b = calc(withSelf);
        assertThat(b.level()).isEqualTo(a.level());
        assertThat(b.masteryScore()).isEqualTo(a.masteryScore());
        assertThat(b.confidence()).isEqualTo(a.confidence());
        assertThat(b.decaying()).isEqualTo(a.decaying());
    }
}
