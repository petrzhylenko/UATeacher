package ua.uateacher.common.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.experimental.UtilityClass;

/**
 * Deterministic item selection for the diagnostic (ARCH-01 §6.3), as a pure function of the answers so far:
 *
 * <ol>
 *   <li>start with the competencies of the student's grade, self-reported topics first, then in curriculum order;
 *   <li>a competency is settled by two consistent results, or by the majority of three when the first two disagree;
 *   <li>a failed competency puts its REQUIRED prerequisites next (down); a passed one queues its dependents last (up);
 *   <li>stop when nothing is left to probe or the item budget is used up.
 * </ol>
 *
 * The queue is replayed from the results on every call, so the session keeps no selection state and the same answers
 * always lead to the same next item.
 */
@UtilityClass
public class DiagnosticSelector {
    public static final String VERSION = "diagnostic-select-v1";
    static final int MAX_PER_COMPETENCY = 3;

    public enum Reason {
        START,
        DOWN_ON_FAIL,
        UP_ON_PASS,
        CONFIRM
    }

    public enum Verdict {
        OPEN,
        PASSED,
        FAILED
    }

    /** @param order position in the curriculum (node order, then code); lower comes first */
    public record Competency(UUID id, int grade, int order) {}

    /** A REQUIRED dependency: {@code dependent} builds on {@code prerequisite}. */
    public record Edge(UUID dependent, UUID prerequisite) {}

    public record Result(UUID competencyId, boolean passed) {}

    public record Pick(UUID competencyId, int difficulty, Reason reason) {}

    /**
     * @param grade the enrollment's grade: competencies of this grade are the starting points (all of them when none
     *     has this grade)
     * @param preferred competencies the student reported working on recently; probed first
     * @param results answers so far, in order
     */
    public Optional<Pick> next(
            Collection<Competency> competencies,
            Collection<Edge> edges,
            int grade,
            Set<UUID> preferred,
            List<Result> results,
            int budget) {
        if (results.size() >= budget) return Optional.empty();
        Map<UUID, Competency> byId = new LinkedHashMap<>();
        competencies.forEach(c -> byId.put(c.id(), c));
        Map<UUID, List<Boolean>> outcomes = new HashMap<>();
        results.forEach(r -> outcomes.computeIfAbsent(r.competencyId(), k -> new ArrayList<>())
                .add(r.passed()));
        Map<UUID, List<UUID>> prerequisites = new HashMap<>();
        Map<UUID, List<UUID>> dependents = new HashMap<>();
        for (Edge e : edges) {
            if (!byId.containsKey(e.dependent()) || !byId.containsKey(e.prerequisite())) continue;
            prerequisites.computeIfAbsent(e.dependent(), k -> new ArrayList<>()).add(e.prerequisite());
            dependents.computeIfAbsent(e.prerequisite(), k -> new ArrayList<>()).add(e.dependent());
        }
        Comparator<UUID> curriculumOrder =
                Comparator.comparingInt((UUID id) -> byId.get(id).order()).thenComparing(UUID::toString);

        List<UUID> start = byId.values().stream()
                .filter(c -> c.grade() == grade)
                .map(Competency::id)
                .toList();
        if (start.isEmpty()) start = List.copyOf(byId.keySet());
        Set<UUID> preferredSet = Objects.requireNonNullElse(preferred, Set.of());
        start = start.stream()
                .sorted(Comparator.comparing((UUID id) -> !preferredSet.contains(id))
                        .thenComparing(curriculumOrder))
                .toList();

        record Queued(UUID id, Reason reason) {}
        Deque<Queued> queue = new ArrayDeque<>();
        Set<UUID> seen = new HashSet<>();
        Set<UUID> processed = new HashSet<>();
        for (UUID id : start) if (seen.add(id)) queue.addLast(new Queued(id, Reason.START));

        while (!queue.isEmpty()) {
            Queued q = queue.pollFirst();
            if (!processed.add(q.id())) continue;
            List<Boolean> o = outcomes.getOrDefault(q.id(), List.of());
            Verdict v = verdict(o);
            if (v == Verdict.OPEN)
                return Optional.of(new Pick(q.id(), difficulty(q.reason()), o.isEmpty() ? q.reason() : Reason.CONFIRM));
            if (v == Verdict.FAILED) {
                // prerequisites go next, also those already waiting further back in the queue
                List<UUID> down = prerequisites.getOrDefault(q.id(), List.of()).stream()
                        .filter(id -> !processed.contains(id))
                        .sorted(curriculumOrder.reversed())
                        .toList();
                for (UUID id : down) {
                    seen.add(id);
                    queue.removeIf(w -> w.id().equals(id));
                    queue.addFirst(new Queued(id, Reason.DOWN_ON_FAIL));
                }
            } else {
                dependents.getOrDefault(q.id(), List.of()).stream()
                        .filter(seen::add)
                        .sorted(curriculumOrder)
                        .forEach(id -> queue.addLast(new Queued(id, Reason.UP_ON_PASS)));
            }
        }
        return Optional.empty();
    }

    /** Two consistent results settle a competency; after a disagreement the third decides. */
    public Verdict verdict(List<Boolean> outcomes) {
        int n = outcomes.size();
        if (n < 2) return Verdict.OPEN;
        if (n == 2)
            return outcomes.get(0).equals(outcomes.get(1))
                    ? (outcomes.get(0) ? Verdict.PASSED : Verdict.FAILED)
                    : Verdict.OPEN;
        long passed = outcomes.stream().limit(MAX_PER_COMPETENCY).filter(b -> b).count();
        return passed * 2 > Math.min(n, MAX_PER_COMPETENCY) ? Verdict.PASSED : Verdict.FAILED;
    }

    /** Grade-level items at middle difficulty; prerequisites are probed a step easier. */
    static int difficulty(Reason reason) {
        return reason == Reason.DOWN_ON_FAIL ? 2 : 3;
    }
}
