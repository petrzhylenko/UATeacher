package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.AttemptStatus;
import ua.uateacher.common.domain.GenderedForms;
import ua.uateacher.common.domain.MaterialKind;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.ExceptionUtils;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.student.model.HintView;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.llm.PromptGuard;
import ua.uateacher.persistence.jpa.entity.AttemptItemResponse;
import ua.uateacher.persistence.jpa.entity.HintEvent;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.repository.AttemptItemResponseRepository;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.HintEventRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.TaskAttemptRepository;
import ua.uateacher.persistence.jpa.repository.TaskItemRepository;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.HintService;
import ua.uateacher.service.support.HintGuard;

/**
 * T-08.4.2 (D-112). Checks run in a short transaction, the model call outside any, and the hint is stored in a second
 * transaction that checks the limits again. The prompt gets the question, the student's current answer, the earlier
 * hints and the lesson text, never the answer key (D-65); a hint that still reveals the answer is asked for once more
 * and then refused, and a refused or failed hint is not stored, so it costs no independence.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HintServiceImpl implements HintService {
    static final String PROMPT = "item-hint";
    /** v2: gender-neutral hints (D-120). */
    static final String PROMPT_VERSION = "v2";

    static final int MAX_LEVEL = 3;
    static final int MAX_PER_ATTEMPT = 10; // ARCH-06 rate limit
    private static final int LESSON_CHARS = 4000;
    private static final int HINT_MAX = 500;
    /** Gender-neutral, as the prompt asks of the model (D-120, ARCH-09 §6.2). */
    private static final String ROLE_WORD = "дитина";

    private final TaskAttemptRepository attempts;
    private final TaskItemRepository items;
    private final AttemptItemResponseRepository responses;
    private final HintEventRepository hints;
    private final LearningMaterialRepository materials;
    private final EnrollmentRepository enrollments;
    private final StudentRepository students;
    private final AiGateway ai;
    private final TransactionTemplate tx;
    private final Clock clock;

    private record Prepared(
            UUID attemptId,
            UUID studentId,
            TaskItem item,
            int level,
            String featureContext,
            String instructions,
            String answer,
            List<String> earlierHints,
            String lesson,
            List<String> names) {}

    @Override
    public HintView request(UUID attemptId, UUID itemId) {
        UUID studentId = RequestContext.actor().uuid();
        Prepared p = tx.execute(s -> prepare(attemptId, itemId, studentId));
        Objects.requireNonNull(p);
        LlmResult accepted = null;
        String content = null;
        for (int call = 1; call <= 2 && Objects.isNull(content); call++) {
            LlmResult r = call(p, call > 1);
            String text = clean(r.text());
            if (!StringUtils.hasText(text) || HintGuard.reveals(p.item(), text)) {
                log.warn("Hint for item {} rejected on call {}: empty or reveals the answer", itemId, call);
                continue;
            }
            int gendered = GenderedForms.count(text);
            if (gendered > 0)
                log.warn("Hint of invocation {} has {} gendered form(s) (D-120)", r.invocationId(), gendered);
            accepted = r;
            content = text;
        }
        throwIf(Objects.isNull(content), ErrorCode.HINT_UNAVAILABLE);
        UUID invocationId = accepted.invocationId();
        String finalContent = content;
        return tx.execute(s -> store(p, finalContent, invocationId));
    }

    private Prepared prepare(UUID attemptId, UUID itemId, UUID studentId) {
        TaskAttempt a = attempts.findOwned(attemptId, studentId).orElseThrow(() -> notFound("TaskAttempt"));
        throwIf(a.getStatus() != AttemptStatus.DRAFT, ErrorCode.INVALID_STATE, "Attempt", a.getStatus());
        LearningTask task = a.getTask();
        throwIf(task.getMode() == TaskMode.EXAMINER, ErrorCode.HINTS_NOT_ALLOWED); // A5
        TaskItem item = items.findById(itemId)
                .filter(i -> i.getTaskId().equals(task.getId()) && i.getVariantNo() == a.getVariantNo())
                .orElseThrow(() -> notFound("TaskItem"));
        int level = levelFor(attemptId, itemId);
        var enrollment = enrollments.findById(task.getEnrollmentId()).orElseThrow();
        Student student = students.findById(task.getStudentId()).orElseThrow();
        String answer = responses
                .findById(new AttemptItemResponse.Key(attemptId, itemId))
                .map(AttemptItemResponse::getResponse)
                .map(r -> describe(item, r))
                .orElse("(ще немає відповіді)");
        List<String> earlier = hints.findByAttemptIdOrderByRequestedAt(attemptId).stream()
                .filter(h -> itemId.equals(h.getTaskItemId()))
                .map(HintEvent::getContentUk)
                .toList();
        String lesson = materials.findAllById(task.getMaterialIds()).stream()
                .filter(m -> m.getKind() == MaterialKind.LESSON)
                .min(Comparator.comparingInt(LearningMaterial::getOrdinal))
                .map(m -> Objects.requireNonNullElse(m.getTextContent(), ""))
                .map(t -> t.length() <= LESSON_CHARS ? t : t.substring(0, LESSON_CHARS))
                .orElse("");
        String context = "Предмет: " + enrollment.getSubject().getNameUk() + "\nКлас: " + enrollment.getGrade()
                + "\nТип запитання: " + item.getItemType().name() + "\nРівень підказки: " + level + " з " + MAX_LEVEL
                + "\n";
        return new Prepared(
                attemptId,
                studentId,
                item,
                level,
                context,
                Objects.requireNonNullElse(task.getInstructionsUk(), ""),
                answer,
                earlier,
                lesson,
                Stream.of(student.getFirstName(), student.getLastName())
                        .filter(StringUtils::hasText)
                        .toList());
    }

    private int levelFor(UUID attemptId, UUID itemId) {
        throwIf(hints.countByAttemptId(attemptId) >= MAX_PER_ATTEMPT, ErrorCode.HINT_LIMIT_REACHED);
        int level = (int) hints.countByAttemptIdAndTaskItemId(attemptId, itemId) + 1;
        throwIf(level > MAX_LEVEL, ErrorCode.HINT_LIMIT_REACHED);
        return level;
    }

    private LlmResult call(Prepared p, boolean again) {
        JsonNode prompt = p.item().getPrompt();
        StringBuilder question = new StringBuilder(prompt.path("text").asString(""));
        int n = 1;
        for (JsonNode o : prompt.path("options"))
            question.append("\n").append(n++).append(") ").append(o.asString(""));
        var b = LlmRequest.builder()
                .purpose("HINT")
                .promptName(PROMPT)
                .promptVersion(PROMPT_VERSION)
                .tier(ModelTier.PRIMARY)
                .effort(Effort.LOW)
                .featureContext(p.featureContext())
                .maxTokens(800)
                .relatedEntityType("TaskAttempt")
                .relatedEntityId(p.attemptId())
                .part(ContentPart.text(PromptGuard.untrusted("task", "", minimize(p.instructions(), p))))
                .part(ContentPart.text(PromptGuard.untrusted("question", "", minimize(question.toString(), p))))
                .part(ContentPart.text(PromptGuard.untrusted("student_answer", "", minimize(p.answer(), p))));
        if (!p.earlierHints().isEmpty())
            b.part(ContentPart.text(PromptGuard.untrusted("earlier_hints", "", String.join("\n", p.earlierHints()))));
        if (StringUtils.hasText(p.lesson()))
            b.part(ContentPart.text(PromptGuard.untrusted("lesson_material", "", minimize(p.lesson(), p))));
        String ask = "Дай одну підказку рівня " + p.level() + ".";
        if (again) ask += " Попередня підказка розкривала відповідь: цього разу не називай відповіді навіть частково.";
        b.part(ContentPart.text(ask));
        try {
            return ai.call(b.build());
        } catch (AiException e) {
            log.warn("Hint for item {} failed: {} ({})", p.item().getId(), e.reason(), e.getMessage());
            throw ExceptionUtils.exception(ErrorCode.HINT_UNAVAILABLE);
        }
    }

    private static String minimize(String text, Prepared p) {
        return PromptGuard.minimize(text, p.names(), ROLE_WORD);
    }

    /** The student's saved answer in words: chosen option texts, the order, the blanks, the number or the text. */
    static String describe(TaskItem item, JsonNode r) {
        List<String> options = new ArrayList<>();
        item.getPrompt().path("options").forEach(o -> options.add(o.asString("")));
        List<String> parts = new ArrayList<>();
        for (String field : List.of("selectedOptions", "order"))
            if (r.has(field)) {
                List<String> chosen = new ArrayList<>();
                for (JsonNode i : r.get(field))
                    chosen.add(i.asInt() < options.size() ? options.get(i.asInt()) : String.valueOf(i.asInt()));
                parts.add(String.join("; ", chosen));
            }
        if (r.has("blanks")) {
            List<String> blanks = new ArrayList<>();
            r.get("blanks").forEach(x -> blanks.add(x.asString("")));
            parts.add(String.join(" | ", blanks));
        }
        if (r.has("number")) parts.add(r.get("number").asString());
        if (r.has("text")) parts.add(r.get("text").asString(""));
        return parts.isEmpty() ? "(ще немає відповіді)" : String.join("\n", parts);
    }

    static String clean(String text) {
        if (!StringUtils.hasText(text)) return null;
        String t = text.replaceAll("[*_`#>\\[\\]]", "").replaceAll("\\s+", " ").strip();
        return t.length() <= HINT_MAX ? t : t.substring(0, HINT_MAX - 1) + "…";
    }

    private HintView store(Prepared p, String content, UUID invocationId) {
        TaskAttempt a =
                attempts.findOwnedLocked(p.attemptId(), p.studentId()).orElseThrow(() -> notFound("TaskAttempt"));
        throwIf(a.getStatus() != AttemptStatus.DRAFT, ErrorCode.INVALID_STATE, "Attempt", a.getStatus());
        int level = levelFor(a.getId(), p.item().getId()); // again: another request may have won meanwhile
        HintEvent h = hints.insert(HintEvent.builder()
                .id(Ids.next())
                .attemptId(a.getId())
                .taskItemId(p.item().getId())
                .hintLevel(level)
                .contentUk(content)
                .requestedAt(clock.instant())
                .modelInvocationId(invocationId)
                .build());
        a.setHintsUsed(a.getHintsUsed() + 1);
        attempts.save(a);
        log.info(
                "Attempt {}: hint level {} for item {}",
                a.getId(),
                level,
                p.item().getId());
        return new HintView(h.getId(), h.getTaskItemId(), h.getHintLevel(), h.getContentUk(), h.getRequestedAt());
    }
}
