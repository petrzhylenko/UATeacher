package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GradingRulesTest {
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final BigDecimal TEN = BigDecimal.TEN;

    private static JsonNode j(String s) {
        return JSON.readTree(s);
    }

    private static BigDecimal score(ItemType t, String key, String response) {
        return DeterministicGrader.score(t, j(key), response == null ? null : j(response), TEN);
    }

    @ParameterizedTest(name = "{0} ~ {1} → {2}")
    @CsvSource(
            delimiter = '|',
            value = {
                "сімʼя|сім'я|true",
                "сім’я|сімʼя|true",
                "Земля.|земля|true",
                "  зелений   ліс |зелений ліс|true",
                "зeмля|земля|true", // Latin e inside a Cyrillic word
                "гудзик|ґудзик|false", // г and ґ are different letters
                "мисто|місто|false",
                "єнот|енот|false",
                "|земля|false",
            })
    void ukrainianAnswersAreComparedAfterNormalization(String given, String accepted, boolean same) {
        assertThat(UkrainianText.sameAnswer(given, accepted)).isEqualTo(same);
    }

    @Test
    void keyCheckedItemsScoreByCode() {
        assertThat(score(ItemType.SINGLE_CHOICE, "{\"correct\":[1]}", "{\"selectedOptions\":[1]}"))
                .isEqualByComparingTo("10");
        assertThat(score(ItemType.SINGLE_CHOICE, "{\"correct\":[1]}", "{\"selectedOptions\":[0]}"))
                .isEqualByComparingTo("0");
        assertThat(score(ItemType.MULTI_CHOICE, "{\"correct\":[0,2]}", "{\"selectedOptions\":[2,0]}"))
                .isEqualByComparingTo("10");
        assertThat(score(ItemType.MULTI_CHOICE, "{\"correct\":[0,2]}", "{\"selectedOptions\":[0]}"))
                .isEqualByComparingTo("0");
        assertThat(score(ItemType.ORDERING, "{\"order\":[2,0,1]}", "{\"order\":[2,0,1]}"))
                .isEqualByComparingTo("10");
        assertThat(score(ItemType.ORDERING, "{\"order\":[2,0,1]}", "{\"order\":[0,1,2]}"))
                .isEqualByComparingTo("0");
        assertThat(score(ItemType.NUMERIC, "{\"value\":0.3,\"tolerance\":0}", "{\"number\":0.30000000000000004}"))
                .isEqualByComparingTo("10");
        assertThat(score(ItemType.NUMERIC, "{\"value\":12,\"tolerance\":0.5}", "{\"number\":12.4}"))
                .isEqualByComparingTo("10");
        assertThat(score(ItemType.NUMERIC, "{\"value\":12,\"tolerance\":0.5}", "{\"number\":12.6}"))
                .isEqualByComparingTo("0");
        assertThat(score(
                        ItemType.FILL_BLANK,
                        "{\"blanks\":[[\"сімʼя\"],[\"ліс\",\"лісок\"],[\"поле\"]]}",
                        "{\"blanks\":[\"сім'я\",\"Лісок\",\"пол\"]}"))
                .isEqualByComparingTo("6.66");
        assertThat(score(ItemType.FILL_BLANK, "{\"blanks\":[[\"ліс\"]]}", null)).isEqualByComparingTo("0");
    }

    @Test
    void totalsGradeAndOutcomeAreComputed() {
        List<Scoring.Band> bands = List.of(
                new Scoring.Band(1, BigDecimal.ZERO), new Scoring.Band(7, new BigDecimal("63")),
                new Scoring.Band(8, new BigDecimal("71")), new Scoring.Band(12, new BigDecimal("97")));
        var result = new Scoring.Criterion("RESULT", new BigDecimal("100"), null);
        var items = List.of(
                new Scoring.ItemScore(new String[] {"RESULT"}, new BigDecimal("2"), new BigDecimal("2")),
                new Scoring.ItemScore(new String[0], new BigDecimal("3"), new BigDecimal("5")),
                new Scoring.ItemScore(new String[] {"RESULT"}, new BigDecimal("2"), new BigDecimal("3")));
        var scores = Scoring.criteria(List.of(result), items);
        BigDecimal total = Scoring.total(scores);
        assertThat(total).isEqualByComparingTo("70"); // 7 of 10 item points
        assertThat(Scoring.grade(total, bands)).isEqualTo(7);
        assertThat(Scoring.outcome(total, new BigDecimal("71"), List.of(result), scores))
                .isEqualTo(EvaluationOutcome.FAIL);
        assertThat(Scoring.grade(new BigDecimal("71"), bands)).isEqualTo(8);
        assertThat(Scoring.grade(new BigDecimal("100"), bands)).isEqualTo(12);

        // a per-criterion minimum fails an otherwise passing total
        var spelling = new Scoring.Criterion("SPELLING", new BigDecimal("40"), new BigDecimal("30"));
        var content = new Scoring.Criterion("CONTENT", new BigDecimal("60"), null);
        var tagged = List.of(
                new Scoring.ItemScore(new String[] {"SPELLING"}, new BigDecimal("1"), new BigDecimal("2")),
                new Scoring.ItemScore(new String[] {"CONTENT"}, new BigDecimal("4"), new BigDecimal("4")));
        var s2 = Scoring.criteria(List.of(spelling, content), tagged);
        assertThat(Scoring.total(s2)).isEqualByComparingTo("80");
        assertThat(Scoring.outcome(Scoring.total(s2), new BigDecimal("71"), List.of(spelling, content), s2))
                .isEqualTo(EvaluationOutcome.FAIL);

        assertThatThrownBy(() -> Scoring.criteria(
                        List.of(new Scoring.Criterion("READING", TEN, null)),
                        List.of(new Scoring.ItemScore(new String[] {"OTHER"}, TEN, TEN))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
