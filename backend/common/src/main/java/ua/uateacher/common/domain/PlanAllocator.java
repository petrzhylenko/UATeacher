package ua.uateacher.common.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.experimental.UtilityClass;

/**
 * Planner v1 (ARCH-01 §9): a deterministic greedy allocator. Work items are taken in priority order (gap on a
 * prerequisite → overdue → deadline → decaying review → new material, then deadline and age) and placed at the earliest
 * time that fits:
 *
 * <ul>
 *   <li>inside an allowed window, never crossing its end (P1, P4);
 *   <li>never more than {@code maxContinuousMinutes} of work in a row: a {@code breakMinutes} BREAK comes first, and a
 *       gap between windows of at least a break resets the count (a break is never shortened);
 *   <li>never more than {@code dailyCapMinutes} of work in a day;
 *   <li>subjects interleave: among items of the best priority class, one of a different subject than the previous
 *       item goes first.
 * </ul>
 *
 * Items longer than the continuous limit are cut to it (the rest is planned by a later run). Items that fit nowhere in
 * the horizon are returned as unscheduled.
 */
@UtilityClass
public class PlanAllocator {

    public enum SlotType {
        TASK_WORK,
        BREAK
    }

    /** An allowed interval of one day, already clipped to availability, the device window and the present. */
    public record Window(LocalDate day, Instant start, Instant end) {}

    public record Limits(int maxContinuousMinutes, int breakMinutes, int dailyCapMinutes) {}

    public record Item(UUID taskId, UUID subjectId, int minutes, int priority, Instant dueAt, Instant createdAt) {}

    public record Slot(SlotType type, UUID taskId, UUID subjectId, Instant start, Instant end) {}

    public record Plan(List<Slot> slots, List<UUID> unscheduled) {}

    public static final Comparator<Item> ORDER = Comparator.comparingInt(Item::priority)
            .thenComparing(Item::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Item::createdAt)
            .thenComparing(Item::taskId);

    public Plan allocate(List<Window> windows, List<Item> items, Limits limits) {
        return allocate(windows, items, limits, Map.of());
    }

    /** As above; {@code usedMinutes} is work already done or planned on a day before the horizon starts. */
    public Plan allocate(List<Window> windows, List<Item> items, Limits limits, Map<LocalDate, Integer> usedMinutes) {
        List<Item> queue = new ArrayList<>(items.stream().sorted(ORDER).toList());
        List<Slot> slots = new ArrayList<>();
        List<Window> sorted =
                windows.stream().sorted(Comparator.comparing(Window::start)).toList();
        LocalDate day = null;
        int dayMinutes = 0;
        int continuous = 0;
        Instant lastWorkEnd = null;
        UUID lastSubject = null;
        Duration pause = Duration.ofMinutes(limits.breakMinutes());

        for (Window w : sorted) {
            if (!w.day().equals(day)) {
                day = w.day();
                dayMinutes = usedMinutes.getOrDefault(day, 0);
                continuous = 0;
                lastSubject = null;
            }
            if (Objects.nonNull(lastWorkEnd)
                    && Duration.between(lastWorkEnd, w.start()).compareTo(pause) >= 0) continuous = 0;
            Instant cursor = w.start();
            while (!queue.isEmpty()) {
                int room = limits.dailyCapMinutes() - dayMinutes;
                Item next = pick(queue, lastSubject, Duration.between(cursor, w.end()), room, continuous, limits);
                if (Objects.isNull(next)) break;
                int minutes = Math.min(next.minutes(), limits.maxContinuousMinutes());
                if (continuous > 0 && continuous + minutes > limits.maxContinuousMinutes()) {
                    Instant breakEnd = cursor.plus(pause);
                    slots.add(new Slot(SlotType.BREAK, null, null, cursor, breakEnd));
                    cursor = breakEnd;
                    continuous = 0;
                }
                Instant end = cursor.plus(Duration.ofMinutes(minutes));
                slots.add(new Slot(SlotType.TASK_WORK, next.taskId(), next.subjectId(), cursor, end));
                queue.remove(next);
                cursor = end;
                continuous += minutes;
                dayMinutes += minutes;
                lastWorkEnd = end;
                lastSubject = next.subjectId();
            }
        }
        return new Plan(List.copyOf(slots), queue.stream().map(Item::taskId).toList());
    }

    /**
     * The first item, in priority order, that fits the rest of the window (with a break first when the continuous
     * limit requires one) and the daily cap; within the best fitting priority class, a different subject is preferred.
     */
    private Item pick(List<Item> queue, UUID lastSubject, Duration left, int room, int continuous, Limits limits) {
        Item best = null;
        for (Item i : queue) {
            if (fits(i, left, room, continuous, limits)) {
                best = i;
                break;
            }
        }
        if (Objects.isNull(best) || Objects.isNull(lastSubject) || !lastSubject.equals(best.subjectId())) return best;
        for (Item i : queue)
            if (i.priority() == best.priority()
                    && !lastSubject.equals(i.subjectId())
                    && fits(i, left, room, continuous, limits)) return i;
        return best;
    }

    private boolean fits(Item i, Duration left, int room, int continuous, Limits limits) {
        int minutes = Math.min(i.minutes(), limits.maxContinuousMinutes());
        boolean needsBreak = continuous > 0 && continuous + minutes > limits.maxContinuousMinutes();
        long need = minutes + (needsBreak ? limits.breakMinutes() : 0);
        return minutes <= room && need <= left.toMinutes();
    }
}
