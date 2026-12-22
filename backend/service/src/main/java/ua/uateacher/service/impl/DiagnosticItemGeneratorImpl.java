package ua.uateacher.service.impl;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.llm.PromptGuard;
import ua.uateacher.persistence.mongo.document.GeneratedExercise;
import ua.uateacher.persistence.mongo.repository.GeneratedExerciseRepository;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.DiagnosticItemGenerator;
import ua.uateacher.service.TaskGenerator.GenerationFailedException;
import ua.uateacher.service.model.DiagnosticItemOutput;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.TaskContextPack;
import ua.uateacher.service.support.TaskItemContent;
import ua.uateacher.service.validation.GeneratedTaskValidator;

/** Up to two model calls, like task generation: the second one gets the first output's problem codes. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DiagnosticItemGeneratorImpl implements DiagnosticItemGenerator {
    static final int MAX_ATTEMPTS = 2;
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final String ROLE_WORD = "учень";

    private final AiGateway ai;
    private final GeneratedTaskValidator validator;
    private final GeneratedExerciseRepository traces;
    private final Clock clock;

    @Override
    public Accepted generate(Request req, UUID itemId) {
        List<UUID> invocations = new ArrayList<>();
        List<String> problems = List.of();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            LlmResult r = call(req, problems);
            invocations.add(r.invocationId());
            GeneratedTaskOutput.Item item = null;
            try {
                item = JSON.treeToValue(r.json(), DiagnosticItemOutput.class)
                        .item()
                        .asTaskItem();
                problems = new ArrayList<>(validator.validateItem(item));
                var type = TaskItemContent.supportedType(item.type());
                if (Objects.nonNull(type) && TaskItemContent.checkMode(type) != CheckMode.DETERMINISTIC)
                    problems.add("NOT_KEY_CHECKED");
            } catch (RuntimeException e) {
                log.warn("Diagnostic item of invocation {} could not be read: {}", r.invocationId(), e.getMessage());
                problems = List.of("OUTPUT_UNREADABLE");
            }
            if (problems.isEmpty()) {
                String traceId = trace(req, r, true, problems, itemId);
                log.info(
                        "Diagnostic item {} generated for competency {} on attempt {} (trace {})",
                        itemId,
                        req.competencyId(),
                        attempt,
                        traceId);
                return new Accepted(item, traceId, invocations);
            }
            trace(req, r, false, problems, null);
            log.warn(
                    "Diagnostic item for competency {} rejected on attempt {}: {}",
                    req.competencyId(),
                    attempt,
                    problems);
        }
        throw new GenerationFailedException("GENERATION_INVALID", "Diagnostic item failed validation: " + problems);
    }

    private LlmResult call(Request req, List<String> previousProblems) {
        var b = LlmRequest.builder()
                .purpose("GENERATE_DIAGNOSTIC_ITEM")
                .promptName(PROMPT)
                .promptVersion(PROMPT_VERSION)
                .tier(ModelTier.PRIMARY)
                .effort(Effort.MEDIUM)
                .featureContext(featureContext(req))
                .maxTokens(4000)
                .relatedEntityType("Competency")
                .relatedEntityId(req.competencyId());
        for (TaskContextPack.Material m : req.materials()) b.part(ContentPart.text(material(m, req)));
        StringBuilder task = new StringBuilder("Склади одне діагностичне питання.");
        if (!req.previousTexts().isEmpty()) {
            task.append("\nУже поставлені питання до цього результату (не повторюй їх):");
            req.previousTexts().forEach(t -> task.append("\n- ").append(t));
        }
        if (!previousProblems.isEmpty())
            task.append("\nПопередній варіант відхилено перевіркою з такими зауваженнями: ")
                    .append(String.join("; ", previousProblems))
                    .append(". Виправ їх у новому варіанті.");
        b.part(ContentPart.text(task.toString()));
        try {
            return ai.call(b.build());
        } catch (AiException e) {
            String code = switch (e.reason()) {
                case INVALID_OUTPUT -> "GENERATION_INVALID";
                case REFUSED -> "AI_REFUSED";
                case UNAVAILABLE -> "AI_UNAVAILABLE";
                case ERROR -> "AI_ERROR";
            };
            throw new GenerationFailedException(code, e.getMessage());
        }
    }

    static String featureContext(Request req) {
        return "Предмет: " + req.subjectName()
                + "\nКлас: " + req.grade()
                + "\nТип завдання: діагностичне питання (без підказок і без зворотного зв'язку)"
                + "\nСкладність: " + req.difficulty() + " з 5"
                + "\n\nРезультат, який перевіряємо: [" + req.competencyCode() + "] " + req.statement() + "\n";
    }

    private static String material(TaskContextPack.Material m, Request req) {
        String label = StringUtils.hasText(m.label())
                ? " label=\"" + m.label().replaceAll("[\"<>]", "").strip() + "\""
                : "";
        String body = (StringUtils.hasText(m.title()) ? m.title() + "\n\n" : "") + m.text();
        return PromptGuard.untrusted(
                "lesson_material",
                "kind=\"" + m.kind() + "\"" + label,
                PromptGuard.minimize(body, req.namesToHide(), ROLE_WORD));
    }

    private String trace(Request req, LlmResult r, boolean passed, List<String> problems, UUID itemId) {
        try {
            var saved = traces.save(new GeneratedExercise(
                    new ObjectId().toHexString(),
                    RequestContext.householdId().toString(),
                    1,
                    clock.instant(),
                    "DIAGNOSTIC",
                    List.of(req.competencyId().toString()),
                    req.difficulty(),
                    req.materials().stream().map(m -> m.id().toString()).toList(),
                    PROMPT + "/" + PROMPT_VERSION,
                    r.invocationId().toString(),
                    Objects.isNull(r.json()) ? r.text() : r.json().toString(),
                    new GeneratedExercise.Validation(passed, problems),
                    passed
                            ? new GeneratedExercise.AcceptedAs("assessment.diagnostic_item", List.of(itemId.toString()))
                            : null));
            return saved.id();
        } catch (RuntimeException e) {
            log.warn("Diagnostic trace of invocation {} not stored: {}", r.invocationId(), e.getMessage());
            return null;
        }
    }
}
