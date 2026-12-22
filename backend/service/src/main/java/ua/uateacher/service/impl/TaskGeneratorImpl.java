package ua.uateacher.service.impl;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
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
import ua.uateacher.service.TaskGenerator;
import ua.uateacher.service.model.CompetencyView;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.TaskContextPack;
import ua.uateacher.service.validation.GeneratedTaskValidator;

/**
 * Up to two model calls: when the first output fails domain validation, the second call gets the problem codes.
 * Schema-invalid output is already retried inside the gateway.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaskGeneratorImpl implements TaskGenerator {
    static final int MAX_ATTEMPTS = 2;
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final String ROLE_WORD = "учень";

    private final AiGateway ai;
    private final GeneratedTaskValidator validator;
    private final GeneratedExerciseRepository traces;
    private final Clock clock;

    @Override
    public Accepted generate(TaskContextPack pack, Collection<String> namesToHide, List<String> earlierItems) {
        List<UUID> invocations = new ArrayList<>();
        List<String> problems = List.of();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            LlmResult r = call(pack, namesToHide, earlierItems, problems);
            invocations.add(r.invocationId());
            GeneratedTaskOutput out;
            try {
                out = JSON.treeToValue(r.json(), GeneratedTaskOutput.class);
                problems = validator.validate(out, pack.competencyRefs().keySet());
            } catch (RuntimeException e) {
                log.warn("Generated task of invocation {} could not be read: {}", r.invocationId(), e.getMessage());
                out = null;
                problems = List.of("OUTPUT_UNREADABLE");
            }
            if (problems.isEmpty()) {
                List<UUID> itemIds = out.items().stream().map(i -> Ids.next()).toList();
                String traceId = trace(pack, r, true, problems, itemIds);
                log.info(
                        "Task generated for lesson {} on attempt {} ({} items, trace {})",
                        pack.lesson().id(),
                        attempt,
                        out.items().size(),
                        traceId);
                return new Accepted(out, itemIds, traceId, invocations);
            }
            trace(pack, r, false, problems, List.of());
            log.warn(
                    "Generated task for lesson {} rejected on attempt {}: {}",
                    pack.lesson().id(),
                    attempt,
                    problems);
        }
        throw new GenerationFailedException("GENERATION_INVALID", "Generated task failed validation: " + problems);
    }

    private LlmResult call(
            TaskContextPack pack, Collection<String> names, List<String> earlierItems, List<String> previousProblems) {
        var b = LlmRequest.builder()
                .purpose("GENERATE_TASK")
                .promptName(PROMPT)
                .promptVersion(PROMPT_VERSION)
                .tier(ModelTier.PRIMARY)
                .effort(Effort.HIGH)
                .featureContext(featureContext(pack))
                .maxTokens(16000)
                .relatedEntityType("LearningMaterial")
                .relatedEntityId(pack.lesson().id());
        b.part(ContentPart.text(material(pack.lesson(), "LESSON", names)));
        for (TaskContextPack.Material m : pack.children()) b.part(ContentPart.text(material(m, m.kind(), names)));
        String task = "Склади одне завдання до цього уроку.";
        if (!earlierItems.isEmpty())
            task += "\nЦе новий варіант контрольного завдання для повторної спроби: ті самі результати навчання і"
                    + " така сама складність, але інші пункти. Не повторюй і не перефразовуй пункти попередніх варіантів:\n"
                    + earlierItems.stream()
                            .map(t -> "- "
                                    + PromptGuard.untrusted(
                                            "earlier_item", "", PromptGuard.minimize(t, names, ROLE_WORD)))
                            .collect(java.util.stream.Collectors.joining("\n"));
        if (!previousProblems.isEmpty())
            task += "\nПопередній варіант відхилено перевіркою з такими зауваженнями: "
                    + String.join("; ", previousProblems)
                    + ". Виправ їх у новому варіанті.";
        b.part(ContentPart.text(task));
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

    static String featureContext(TaskContextPack pack) {
        StringBuilder sb = new StringBuilder()
                .append("Предмет: ")
                .append(pack.subjectName())
                .append("\nКлас: ")
                .append(pack.grade())
                .append("\nТип завдання: вправа до уроку")
                .append("\nСкладність: ")
                .append(pack.difficulty())
                .append(" з 5\n\nОчікувані результати (для competencyRefs):\n");
        if (pack.competencyRefs().isEmpty()) sb.append("(список не надано — залиш competencyRefs порожнім)\n");
        for (Map.Entry<String, CompetencyView> e : pack.competencyRefs().entrySet())
            sb.append(e.getKey())
                    .append(" [")
                    .append(e.getValue().code())
                    .append("] ")
                    .append(e.getValue().statement())
                    .append('\n');
        return sb.toString();
    }

    private static String material(TaskContextPack.Material m, String kind, Collection<String> names) {
        String label = StringUtils.hasText(m.label()) ? " label=\"" + attr(m.label()) + "\"" : "";
        String body = (StringUtils.hasText(m.title()) ? m.title() + "\n\n" : "") + m.text();
        return PromptGuard.untrusted(
                "lesson_material", "kind=\"" + kind + "\"" + label, PromptGuard.minimize(body, names, ROLE_WORD));
    }

    private static String attr(String s) {
        return s.replaceAll("[\"<>]", "").strip();
    }

    private String trace(TaskContextPack pack, LlmResult r, boolean passed, List<String> problems, List<UUID> itemIds) {
        try {
            var saved = traces.save(new GeneratedExercise(
                    new ObjectId().toHexString(),
                    RequestContext.householdId().toString(),
                    1,
                    clock.instant(),
                    "TASK",
                    pack.competencyRefs().values().stream()
                            .map(c -> c.id().toString())
                            .toList(),
                    pack.difficulty(),
                    pack.materialIds().stream().map(UUID::toString).toList(),
                    PROMPT + "/" + PROMPT_VERSION,
                    r.invocationId().toString(),
                    Objects.isNull(r.json()) ? r.text() : r.json().toString(),
                    new GeneratedExercise.Validation(passed, problems),
                    passed
                            ? new GeneratedExercise.AcceptedAs(
                                    "work.task_item",
                                    itemIds.stream().map(UUID::toString).toList())
                            : null));
            return saved.id();
        } catch (RuntimeException e) {
            // The trace is for audit and debugging; a Mongo outage must not lose an accepted task.
            log.warn("Generation trace of invocation {} not stored: {}", r.invocationId(), e.getMessage());
            return null;
        }
    }
}
