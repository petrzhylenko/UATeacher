package ua.uateacher.service.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.GeneratedTaskOutput.Item;
import ua.uateacher.service.support.TaskItemContent;

/**
 * Domain validation of a generated task (ARCH-09 §11.3, T-08.3.2), after the schema check: supported item types,
 * self-consistent answer keys for every DETERMINISTIC item, known competency refs only (CT4), and no answer in the
 * student-visible text. Returns problem codes; empty means accepted.
 */
@Component
@Slf4j
public class GeneratedTaskValidator {
    static final int MIN_ITEMS = 2;
    static final int MAX_ITEMS = 12;
    private static final Pattern BLANK = Pattern.compile("_{3,}");

    public List<String> validate(GeneratedTaskOutput out, Set<String> knownRefs) {
        List<String> problems = new ArrayList<>();
        if (!StringUtils.hasText(out.title())) problems.add("title: BLANK");
        if (!StringUtils.hasText(out.instructions())) problems.add("instructions: BLANK");
        if (out.estimatedMinutes() < 3 || out.estimatedMinutes() > 60) problems.add("estimatedMinutes: OUT_OF_RANGE");
        if (out.items().size() < MIN_ITEMS || out.items().size() > MAX_ITEMS) problems.add("items: COUNT_OUT_OF_RANGE");
        String visibleTaskText = String.join(
                "\n",
                Objects.requireNonNullElse(out.title(), ""),
                Objects.requireNonNullElse(out.description(), ""),
                Objects.requireNonNullElse(out.instructions(), ""));
        for (int i = 0; i < out.items().size(); i++) {
            String at = "items[" + i + "]: ";
            item(out.items().get(i), knownRefs, visibleTaskText).forEach(p -> problems.add(at + p));
        }
        if (!problems.isEmpty()) log.debug("Generated task rejected: {}", problems);
        return problems;
    }

    /** One stand-alone item (a diagnostic question): the same per-type checks, no competency refs. */
    public List<String> validateItem(Item it) {
        List<String> problems = item(it, Set.of(), "");
        if (!problems.isEmpty()) log.debug("Generated item rejected: {}", problems);
        return problems;
    }

    private List<String> item(Item it, Set<String> knownRefs, String visibleTaskText) {
        List<String> p = new ArrayList<>();
        ItemType type = TaskItemContent.supportedType(it.type());
        if (Objects.isNull(type)) {
            p.add("UNSUPPORTED_TYPE");
            return p;
        }
        if (!StringUtils.hasText(it.text())) p.add("TEXT_BLANK");
        if (it.points() < 1 || it.points() > 5) p.add("POINTS_OUT_OF_RANGE");
        for (String ref : it.competencyRefs()) if (!knownRefs.contains(ref)) p.add("UNKNOWN_COMPETENCY_REF " + ref);
        String text = Objects.requireNonNullElse(it.text(), "");
        switch (type) {
            case SINGLE_CHOICE -> {
                options(it, 2, 6, p);
                if (it.correctOptions().size() != 1) p.add("KEY_NEEDS_ONE_OPTION");
                indexes(it, p);
            }
            case MULTI_CHOICE -> {
                options(it, 3, 8, p);
                if (it.correctOptions().isEmpty()) p.add("KEY_MISSING");
                if (new HashSet<>(it.correctOptions()).size()
                        != it.correctOptions().size()) p.add("KEY_DUPLICATE");
                indexes(it, p);
            }
            case ORDERING -> {
                options(it, 2, 10, p);
                int n = it.options().size();
                boolean permutation = it.correctOptions().size() == n
                        && new HashSet<>(it.correctOptions())
                                .equals(new HashSet<>(
                                        IntStream.range(0, n).boxed().toList()));
                if (!permutation) p.add("KEY_NOT_A_PERMUTATION");
                else if (IntStream.range(0, n).allMatch(i -> it.correctOptions().get(i) == i))
                    p.add("ORDER_ALREADY_SHOWN");
            }
            case FILL_BLANK -> {
                long gaps = BLANK.matcher(text).results().count();
                if (gaps == 0) p.add("NO_BLANKS");
                if (gaps != it.blankAnswers().size()) p.add("BLANK_COUNT_MISMATCH");
                for (List<String> accepted : it.blankAnswers()) {
                    if (Objects.isNull(accepted) || accepted.stream().noneMatch(StringUtils::hasText)) {
                        p.add("KEY_MISSING");
                        continue;
                    }
                    String first = accepted.getFirst().strip();
                    if (first.length() >= 4 && containsWord(text, first)) p.add("ANSWER_LEAK");
                }
            }
            case NUMERIC -> {
                if (Objects.isNull(it.numericAnswer())
                        || it.numericAnswer().isNaN()
                        || it.numericAnswer().isInfinite()) p.add("KEY_MISSING");
                if (it.tolerance() < 0) p.add("NEGATIVE_TOLERANCE");
            }
            case FREE_TEXT -> {
                String ref = it.referenceAnswer().strip();
                if (ref.isEmpty()) p.add("REFERENCE_ANSWER_MISSING");
                else if (ref.length() >= 8 && (containsText(text, ref) || containsText(visibleTaskText, ref)))
                    p.add("ANSWER_LEAK");
            }
            default -> p.add("UNSUPPORTED_TYPE");
        }
        return p;
    }

    private void options(Item it, int min, int max, List<String> p) {
        List<String> o = it.options();
        if (o.size() < min || o.size() > max) p.add("OPTION_COUNT_OUT_OF_RANGE");
        if (o.stream().anyMatch(s -> !StringUtils.hasText(s))) p.add("OPTION_BLANK");
        Set<String> distinct = new HashSet<>();
        for (String s : o) if (Objects.nonNull(s) && !distinct.add(norm(s))) p.add("OPTION_DUPLICATE");
    }

    private void indexes(Item it, List<String> p) {
        for (Integer i : it.correctOptions())
            if (Objects.isNull(i) || i < 0 || i >= it.options().size()) {
                p.add("KEY_INDEX_OUT_OF_RANGE");
                return;
            }
    }

    private static boolean containsWord(String text, String word) {
        return Pattern.compile("(?iu)(?<![\\p{L}])" + Pattern.quote(word) + "(?![\\p{L}])")
                .matcher(text)
                .find();
    }

    private static boolean containsText(String text, String part) {
        return norm(text).contains(norm(part));
    }

    private static String norm(String s) {
        return s.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
