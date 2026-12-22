package ua.uateacher.service.validation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.ErrorSeverity;
import ua.uateacher.common.domain.NextAction;
import ua.uateacher.common.domain.QuoteMatcher;
import ua.uateacher.service.model.EvaluationProposal;
import ua.uateacher.service.model.GradingInput;

/**
 * ARCH-01 §6.2 step 3: every graded question is scored exactly once and within its range, error codes come from the
 * allowed list, and every quote is a verbatim part of that question's answer (anti-hallucination). Returns problem
 * codes; an empty list accepts the proposal.
 */
@Component
public class EvaluationProposalValidator {
    static final BigDecimal HALF = new BigDecimal("0.5");

    public List<String> validate(EvaluationProposal p, Map<String, GradingInput.Item> graded, Set<String> codes) {
        List<String> problems = new ArrayList<>();
        if (Objects.isNull(p.items()) || Objects.isNull(p.errors())) return List.of("MISSING_FIELDS");
        if (p.confidence() < 0 || p.confidence() > 1) problems.add("CONFIDENCE_OUT_OF_RANGE");
        if (!enumValue(NextAction.class, p.recommendedNextAction())) problems.add("UNKNOWN_NEXT_ACTION");
        if (!StringUtils.hasText(p.feedbackUk())) problems.add("FEEDBACK_EMPTY");

        Set<String> seen = new HashSet<>();
        for (EvaluationProposal.Item i : p.items()) {
            GradingInput.Item item = graded.get(i.itemRef());
            if (Objects.isNull(item)) {
                problems.add(i.itemRef() + ": UNKNOWN_ITEM");
                continue;
            }
            if (!seen.add(i.itemRef())) problems.add(i.itemRef() + ": DUPLICATE_ITEM");
            if (Objects.isNull(i.points())
                    || i.points().signum() < 0
                    || i.points().compareTo(item.maxPoints()) > 0) problems.add(i.itemRef() + ": POINTS_OUT_OF_RANGE");
            else if (i.points().remainder(HALF).signum() != 0) problems.add(i.itemRef() + ": POINTS_NOT_HALF_STEPS");
            for (String q : Objects.requireNonNullElse(i.evidenceQuotes(), List.<String>of()))
                if (!QuoteMatcher.contains(item.text(), q)) problems.add(i.itemRef() + ": QUOTE_NOT_FOUND");
        }
        for (String ref : graded.keySet()) if (!seen.contains(ref)) problems.add(ref + ": ITEM_NOT_SCORED");

        for (EvaluationProposal.Error e : p.errors()) {
            GradingInput.Item item = graded.get(e.itemRef());
            if (Objects.isNull(item)) {
                problems.add("errors " + e.itemRef() + ": UNKNOWN_ITEM");
                continue;
            }
            if (!codes.contains(e.code())) problems.add("errors " + e.itemRef() + ": UNKNOWN_ERROR_CODE " + e.code());
            if (!enumValue(ErrorSeverity.class, e.severity()))
                problems.add("errors " + e.itemRef() + ": UNKNOWN_SEVERITY");
            if (StringUtils.hasText(e.quote()) && !QuoteMatcher.contains(item.text(), e.quote()))
                problems.add("errors " + e.itemRef() + ": QUOTE_NOT_FOUND");
        }
        return problems.stream().distinct().toList();
    }

    private static <E extends Enum<E>> boolean enumValue(Class<E> type, String value) {
        if (Objects.isNull(value)) return false;
        try {
            Enum.valueOf(type, value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
