package ua.uateacher.service.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.service.model.EvaluationProposal;
import ua.uateacher.service.model.GradingInput;

/** Each rule of ARCH-01 §6.2 step 3 has a rejecting case (T-07.3.3). */
class EvaluationProposalValidatorTest {
    private static final JsonMapper JSON = JsonMapper.shared();
    private final EvaluationProposalValidator validator = new EvaluationProposalValidator();
    private final GradingInput.Item q2 = new GradingInput.Item(
            UUID.randomUUID(),
            2,
            ItemType.FREE_TEXT,
            CheckMode.AI,
            JSON.readTree("{\"text\":\"Поясни.\"}"),
            JSON.readTree("{\"referenceAnswer\":\"Корінь — спільна частина.\"}"),
            new BigDecimal("4"),
            new String[0],
            JSON.readTree("{\"text\":\"Корінь — це спільна частина сло'в.\"}"));
    private final Map<String, GradingInput.Item> graded = Map.of("Q2", q2);
    private final Set<String> codes = Set.of("UKR.SPELLING", "GEN.OTHER");

    private static EvaluationProposal proposal(
            List<EvaluationProposal.Item> items, List<EvaluationProposal.Error> errors) {
        return new EvaluationProposal(items, errors, true, 0.9, "ADVANCE", "Молодець.");
    }

    private static EvaluationProposal.Item item(String ref, String points, String... quotes) {
        return new EvaluationProposal.Item(ref, new BigDecimal(points), "ok", List.of(quotes));
    }

    private static EvaluationProposal.Error error(String ref, String code, String quote, String severity) {
        return new EvaluationProposal.Error(ref, code, quote, "слів", "Апостроф тут не потрібен.", severity);
    }

    @Test
    void aValidProposalPasses() {
        // apostrophe variants count as the same text (QuoteMatcher)
        var p = proposal(
                List.of(item("Q2", "3.5", "спільна частина", "сло’в")),
                List.of(error("Q2", "UKR.SPELLING", "сло'в", "MINOR")));
        assertThat(validator.validate(p, graded, codes)).isEmpty();
    }

    @Test
    void everyRuleRejects() {
        assertThat(validator.validate(proposal(List.of(item("Q2", "5")), List.of()), graded, codes))
                .containsExactly("Q2: POINTS_OUT_OF_RANGE");
        assertThat(validator.validate(proposal(List.of(item("Q2", "-1")), List.of()), graded, codes))
                .containsExactly("Q2: POINTS_OUT_OF_RANGE");
        assertThat(validator.validate(proposal(List.of(item("Q2", "1.3")), List.of()), graded, codes))
                .containsExactly("Q2: POINTS_NOT_HALF_STEPS");
        assertThat(validator.validate(proposal(List.of(item("Q2", "2", "корінь слова")), List.of()), graded, codes))
                .containsExactly("Q2: QUOTE_NOT_FOUND");
        assertThat(validator.validate(proposal(List.of(item("Q2", "2"), item("Q3", "1")), List.of()), graded, codes))
                .containsExactly("Q3: UNKNOWN_ITEM");
        assertThat(validator.validate(proposal(List.of(item("Q2", "2"), item("Q2", "2")), List.of()), graded, codes))
                .containsExactly("Q2: DUPLICATE_ITEM");
        assertThat(validator.validate(proposal(List.of(), List.of()), graded, codes))
                .containsExactly("Q2: ITEM_NOT_SCORED");
        assertThat(validator.validate(
                        proposal(List.of(item("Q2", "2")), List.of(error("Q2", "MATH.UNITS", "сло'в", "MINOR"))),
                        graded,
                        codes))
                .containsExactly("errors Q2: UNKNOWN_ERROR_CODE MATH.UNITS");
        assertThat(validator.validate(
                        proposal(List.of(item("Q2", "2")), List.of(error("Q2", "UKR.SPELLING", "слово", "MINOR"))),
                        graded,
                        codes))
                .containsExactly("errors Q2: QUOTE_NOT_FOUND");
        assertThat(validator.validate(
                        proposal(List.of(item("Q2", "2")), List.of(error("Q2", "UKR.SPELLING", "сло'в", "HUGE"))),
                        graded,
                        codes))
                .containsExactly("errors Q2: UNKNOWN_SEVERITY");
        var bad = new EvaluationProposal(List.of(item("Q2", "2")), List.of(), false, 1.5, "PRAISE", " ");
        assertThat(validator.validate(bad, graded, codes))
                .containsExactly("CONFIDENCE_OUT_OF_RANGE", "UNKNOWN_NEXT_ACTION", "FEEDBACK_EMPTY");
    }
}
