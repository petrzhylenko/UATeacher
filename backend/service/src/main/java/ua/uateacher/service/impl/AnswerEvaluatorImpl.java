package ua.uateacher.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.GenderedForms;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.llm.PromptGuard;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.AnswerEvaluator;
import ua.uateacher.service.RawOutputService;
import ua.uateacher.service.model.EvaluationProposal;
import ua.uateacher.service.model.GradingInput;
import ua.uateacher.service.model.RawOutput;
import ua.uateacher.service.validation.EvaluationProposalValidator;

/**
 * Primary proposal on the PRIMARY tier (one retry with the problem codes when it fails validation). Below the
 * confidence threshold θ, three independent samples on the RECHECK tier: the median per item, accepted when the
 * median confidence reaches θ and the samples would move the task total by at most {@value #MAX_SPREAD} points of 100
 * (ARCH-01 §6.2 step 5, Q-A7). Every output is kept in Mongo (OQ-8). The student's name never reaches the model.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AnswerEvaluatorImpl implements AnswerEvaluator {
    static final double THETA = 0.75;
    static final int RECHECK_SAMPLES = 3;
    static final int MAX_SPREAD = 10;
    private static final int MAX_PRIMARY_ATTEMPTS = 2;
    private static final JsonMapper JSON = JsonMapper.shared();
    /** Gender-neutral, as the prompt asks of the model (D-120, ARCH-09 §6.2). */
    private static final String ROLE_WORD = "дитина";

    private final AiGateway ai;
    private final EvaluationProposalValidator validator;
    private final RawOutputService rawOutputs;

    @Override
    public Result evaluate(GradingInput in, List<GradingInput.Item> graded) {
        Map<String, GradingInput.Item> byRef = graded.stream()
                .collect(
                        Collectors.toMap(GradingInput.Item::ref, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        List<UUID> invocations = new ArrayList<>();
        List<String> problems = List.of();
        EvaluationProposal primary = null;
        String rawRef = null;
        for (int attempt = 1; attempt <= MAX_PRIMARY_ATTEMPTS && Objects.isNull(primary); attempt++) {
            LlmResult r = call(in, byRef, problems, ModelTier.PRIMARY, Effort.HIGH, invocations);
            Checked c = check(r, byRef, in);
            rawRef = trace(in, r, c.problems());
            if (c.problems().isEmpty()) primary = c.proposal();
            else {
                problems = c.problems();
                log.warn("Evaluation {}: proposal rejected on attempt {}: {}", in.evaluationId(), attempt, problems);
            }
        }
        if (Objects.isNull(primary))
            throw new EvaluationFailedException(
                    "INVALID_OUTPUT", "Proposal failed validation: " + problems, invocations);
        if (primary.confidence() >= THETA)
            return new Result(Verdict.ACCEPTED, primary, primary.confidence(), false, 1, null, invocations, rawRef);

        log.info(
                "Evaluation {}: confidence {} below {}, rechecking with {} samples",
                in.evaluationId(),
                primary.confidence(),
                THETA,
                RECHECK_SAMPLES);
        List<EvaluationProposal> samples = new ArrayList<>();
        for (int i = 0; i < RECHECK_SAMPLES; i++) {
            LlmResult r = call(in, byRef, List.of(), ModelTier.RECHECK, Effort.XHIGH, invocations);
            Checked c = check(r, byRef, in);
            rawRef = trace(in, r, c.problems());
            if (c.problems().isEmpty()) samples.add(c.proposal());
            else log.warn("Evaluation {}: recheck sample {} rejected: {}", in.evaluationId(), i + 1, c.problems());
        }
        if (samples.size() < 2)
            throw new EvaluationFailedException(
                    "RECHECK_INVALID", samples.size() + " valid recheck samples of " + RECHECK_SAMPLES, invocations);
        BigDecimal taskPoints =
                in.items().stream().map(GradingInput.Item::maxPoints).reduce(BigDecimal.ZERO, BigDecimal::add);
        return combine(samples, byRef, taskPoints, invocations, rawRef);
    }

    /**
     * Median points per item (the lower median for an even count: strict), the representative sample for text. The
     * spread is measured on the task total (0–100): how far apart the samples would put it.
     */
    static Result combine(
            List<EvaluationProposal> samples,
            Map<String, GradingInput.Item> byRef,
            BigDecimal possible,
            List<UUID> invocations,
            String rawRef) {
        List<BigDecimal> totals =
                samples.stream().map(s -> share(s, possible)).sorted().toList();
        BigDecimal spread = totals.getLast().subtract(totals.getFirst());
        double confidence = median(samples.stream()
                        .map(s -> BigDecimal.valueOf(s.confidence()))
                        .toList())
                .doubleValue();
        List<EvaluationProposal.Item> items = new ArrayList<>();
        for (String ref : byRef.keySet()) {
            List<BigDecimal> points = samples.stream()
                    .flatMap(s -> s.items().stream())
                    .filter(i -> i.itemRef().equals(ref))
                    .map(EvaluationProposal.Item::points)
                    .toList();
            BigDecimal median = median(points);
            EvaluationProposal.Item closest = samples.stream()
                    .flatMap(s -> s.items().stream())
                    .filter(i -> i.itemRef().equals(ref))
                    .min(Comparator.comparing(i -> i.points().subtract(median).abs()))
                    .orElseThrow();
            items.add(new EvaluationProposal.Item(ref, median, closest.justification(), closest.evidenceQuotes()));
        }
        BigDecimal medianTotal = median(totals);
        EvaluationProposal representative = samples.stream()
                .min(Comparator.comparing(
                        s -> share(s, possible).subtract(medianTotal).abs()))
                .orElseThrow();
        EvaluationProposal combined = new EvaluationProposal(
                items,
                representative.errors(),
                representative.demonstratesUnderstanding(),
                confidence,
                representative.recommendedNextAction(),
                representative.feedbackUk());
        Verdict verdict = spread.compareTo(BigDecimal.valueOf(MAX_SPREAD)) > 0
                ? Verdict.SAMPLES_DISAGREE
                : confidence < THETA ? Verdict.LOW_CONFIDENCE : Verdict.ACCEPTED;
        return new Result(verdict, combined, confidence, true, samples.size(), spread, invocations, rawRef);
    }

    private static BigDecimal share(EvaluationProposal s, BigDecimal possible) {
        BigDecimal earned =
                s.items().stream().map(EvaluationProposal.Item::points).reduce(BigDecimal.ZERO, BigDecimal::add);
        return earned.multiply(BigDecimal.valueOf(100)).divide(possible, 2, RoundingMode.DOWN);
    }

    private static BigDecimal median(List<BigDecimal> values) {
        List<BigDecimal> sorted = values.stream().sorted().toList();
        return sorted.get((sorted.size() - 1) / 2);
    }

    private record Checked(EvaluationProposal proposal, List<String> problems) {}

    private Checked check(LlmResult r, Map<String, GradingInput.Item> byRef, GradingInput in) {
        try {
            EvaluationProposal p = JSON.treeToValue(r.json(), EvaluationProposal.class);
            int gendered = GenderedForms.count(p.feedbackUk())
                    + p.items().stream()
                            .mapToInt(i -> GenderedForms.count(i.justification()))
                            .sum();
            if (gendered > 0)
                log.warn(
                        "Evaluation output of invocation {} has {} gendered form(s) (D-120)",
                        r.invocationId(),
                        gendered);
            return new Checked(p, validator.validate(p, byRef, in.errorCodes().keySet()));
        } catch (RuntimeException e) {
            log.warn("Evaluation output of invocation {} could not be read: {}", r.invocationId(), e.getMessage());
            return new Checked(null, List.of("OUTPUT_UNREADABLE"));
        }
    }

    private LlmResult call(
            GradingInput in,
            Map<String, GradingInput.Item> byRef,
            List<String> previousProblems,
            ModelTier tier,
            Effort effort,
            List<UUID> invocations) {
        var b = LlmRequest.builder()
                .purpose("EVALUATE_ANSWER")
                .promptName(PROMPT)
                .promptVersion(PROMPT_VERSION)
                .tier(tier)
                .effort(effort)
                .featureContext(featureContext(in))
                .maxTokens(16000)
                .relatedEntityType("Evaluation")
                .relatedEntityId(in.evaluationId());
        for (GradingInput.Item item : byRef.values()) b.part(ContentPart.text(question(item, in.studentNames())));
        String task = "Оціни відповіді на запитання " + String.join(", ", byRef.keySet()) + ".";
        if (!previousProblems.isEmpty())
            task += "\nПопередню оцінку відхилено перевіркою з такими зауваженнями: "
                    + String.join("; ", previousProblems)
                    + ". Виправ їх.";
        b.part(ContentPart.text(task));
        try {
            LlmResult r = ai.call(b.build());
            invocations.add(r.invocationId());
            return r;
        } catch (AiException e) {
            String code = switch (e.reason()) {
                case INVALID_OUTPUT -> "INVALID_OUTPUT";
                case REFUSED -> "AI_REFUSED";
                case UNAVAILABLE -> "AI_UNAVAILABLE";
                case ERROR -> "AI_ERROR";
            };
            throw new EvaluationFailedException(code, e.getMessage(), invocations);
        }
    }

    static String featureContext(GradingInput in) {
        StringBuilder sb = new StringBuilder()
                .append("Предмет: ")
                .append(in.subjectName())
                .append("\nКлас: ")
                .append(in.grade())
                .append("\nСкладність завдання: ")
                .append(in.difficulty())
                .append(" з 5\nЗавдання: ")
                .append(in.taskTitle())
                .append("\nІнструкція для учня: ")
                .append(in.instructions())
                .append("\n\nДозволені коди помилок:\n");
        in.errorCodes()
                .forEach((code, name) ->
                        sb.append(code).append(" — ").append(name).append('\n'));
        return sb.toString();
    }

    private static String question(GradingInput.Item item, List<String> names) {
        String reference = item.answerKey().path("referenceAnswer").asString("");
        String text = item.prompt().path("text").asString("");
        StringBuilder sb = new StringBuilder()
                .append("<question ref=\"")
                .append(item.ref())
                .append("\" maxPoints=\"")
                .append(item.maxPoints().stripTrailingZeros().toPlainString())
                .append("\">\n")
                .append(text)
                .append("\n</question>\n");
        if (StringUtils.hasText(reference))
            sb.append("Еталонна відповідь: ").append(reference).append('\n');
        sb.append(PromptGuard.untrusted(
                "student_response", "ref=\"" + item.ref() + "\"", PromptGuard.minimize(item.text(), names, ROLE_WORD)));
        return sb.toString();
    }

    private String trace(GradingInput in, LlmResult r, List<String> problems) {
        try {
            return rawOutputs.save(RawOutput.builder()
                    .householdId(in.householdId())
                    .kind("EVALUATION")
                    .ownerType("assessment.evaluation")
                    .ownerId(in.evaluationId())
                    .promptVersion(PROMPT + "/" + PROMPT_VERSION)
                    .invocationId(r.invocationId())
                    .rawOutput(Objects.isNull(r.json()) ? r.text() : r.json().toString())
                    .accepted(problems.isEmpty())
                    .violations(problems)
                    .build());
        } catch (RuntimeException e) {
            // the trace is for audit; a Mongo outage must not lose the evaluation
            log.warn("Evaluation trace of invocation {} not stored: {}", r.invocationId(), e.getMessage());
            return null;
        }
    }
}
