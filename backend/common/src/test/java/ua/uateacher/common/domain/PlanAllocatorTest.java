package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import ua.uateacher.common.domain.PlanAllocator.Item;
import ua.uateacher.common.domain.PlanAllocator.Limits;
import ua.uateacher.common.domain.PlanAllocator.Slot;
import ua.uateacher.common.domain.PlanAllocator.SlotType;
import ua.uateacher.common.domain.PlanAllocator.Window;

/** Table tests for the priority and placement rules, property tests for P1/P4 and the caps (T-15.2.3). */
class PlanAllocatorTest {
    static final LocalDate D1 = LocalDate.of(2026, 12, 23);
    static final Instant T0 = Instant.parse("2026-12-23T07:00:00Z"); // 09:00 Kyiv
    static final UUID UKR = UUID.randomUUID();
    static final UUID MATH = UUID.randomUUID();
    static final Limits LIMITS = new Limits(45, 15, 180);

    static Window window(LocalDate day, Instant start, int minutes) {
        return new Window(day, start, start.plus(Duration.ofMinutes(minutes)));
    }

    static Item item(String name, UUID subject, int minutes, int priority) {
        return new Item(
                UUID.nameUUIDFromBytes(name.getBytes()),
                subject,
                minutes,
                priority,
                null,
                T0.minusSeconds(name.hashCode() & 0xffff));
    }

    static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes());
    }

    static List<UUID> order(PlanAllocator.Plan p) {
        return p.slots().stream()
                .filter(s -> s.type() == SlotType.TASK_WORK)
                .map(Slot::taskId)
                .toList();
    }

    @Test
    void priorityOrderComesFirst() {
        var plan = PlanAllocator.allocate(
                List.of(window(D1, T0, 600)),
                List.of(
                        item("new", UKR, 20, 4),
                        item("review", UKR, 20, 3),
                        item("gap", UKR, 20, 0),
                        item("overdue", UKR, 20, 1)),
                LIMITS);
        assertThat(order(plan)).containsExactly(id("gap"), id("overdue"), id("review"), id("new"));
    }

    @Test
    void anEarlierDeadlineGoesFirstWithinAClass() {
        Item later = new Item(id("later"), UKR, 20, 2, T0.plus(Duration.ofDays(3)), T0);
        Item sooner = new Item(id("sooner"), UKR, 20, 2, T0.plus(Duration.ofDays(1)), T0);
        assertThat(order(PlanAllocator.allocate(List.of(window(D1, T0, 600)), List.of(later, sooner), LIMITS)))
                .containsExactly(id("sooner"), id("later"));
    }

    @Test
    void subjectsInterleaveWithinAPriorityClass() {
        var plan = PlanAllocator.allocate(
                List.of(window(D1, T0, 600)),
                List.of(item("u1", UKR, 20, 4), item("u2", UKR, 20, 4), item("m1", MATH, 20, 4)),
                new Limits(120, 15, 180));
        List<UUID> subjects = plan.slots().stream().map(Slot::subjectId).toList();
        assertThat(subjects).containsExactly(UKR, MATH, UKR);
    }

    @Test
    void aBreakComesBeforeTheContinuousLimitIsPassed() {
        var plan = PlanAllocator.allocate(
                List.of(window(D1, T0, 600)), List.of(item("a", UKR, 30, 4), item("b", MATH, 30, 4)), LIMITS);
        assertThat(plan.slots())
                .extracting(Slot::type)
                .containsExactly(SlotType.TASK_WORK, SlotType.BREAK, SlotType.TASK_WORK);
        assertThat(plan.slots().get(1).start()).isEqualTo(T0.plus(Duration.ofMinutes(30)));
        assertThat(plan.slots().get(2).start()).isEqualTo(T0.plus(Duration.ofMinutes(45)));
    }

    @Test
    void nothingCrossesTheWindowEndAndTheRestMovesToTheNextDay() {
        Window shortDay = window(D1, T0, 40);
        Window nextDay = window(D1.plusDays(1), T0.plus(Duration.ofDays(1)), 600);
        var plan = PlanAllocator.allocate(
                List.of(shortDay, nextDay), List.of(item("a", UKR, 30, 4), item("b", MATH, 30, 4)), LIMITS);
        assertThat(plan.slots()).hasSize(2);
        assertThat(plan.slots().get(1).start()).isEqualTo(nextDay.start());
        assertThat(plan.unscheduled()).isEmpty();
    }

    @Test
    void theDailyCapHoldsAndWhatDoesNotFitIsReported() {
        var plan = PlanAllocator.allocate(
                List.of(window(D1, T0, 600)),
                List.of(item("a", UKR, 40, 4), item("b", MATH, 40, 4), item("c", UKR, 40, 4)),
                new Limits(45, 15, 90));
        assertThat(order(plan)).hasSize(2);
        assertThat(plan.unscheduled()).hasSize(1);
    }

    @Test
    void workAlreadyDoneTodayCountsTowardTheCap() {
        var plan = PlanAllocator.allocate(
                List.of(window(D1, T0, 600)),
                List.of(item("a", UKR, 40, 4), item("b", MATH, 40, 4)),
                new Limits(45, 15, 90),
                java.util.Map.of(D1, 50));
        assertThat(order(plan)).hasSize(1);
    }

    @Test
    void aLongItemIsCutToTheContinuousLimit() {
        var plan = PlanAllocator.allocate(List.of(window(D1, T0, 600)), List.of(item("long", UKR, 90, 4)), LIMITS);
        Slot s = plan.slots().getFirst();
        assertThat(Duration.between(s.start(), s.end())).isEqualTo(Duration.ofMinutes(45));
    }

    @Test
    void aGapBetweenWindowsOfABreakResetsTheCount() {
        Window morning = window(D1, T0, 45);
        Window later = window(D1, T0.plus(Duration.ofMinutes(60)), 120);
        var plan = PlanAllocator.allocate(
                List.of(morning, later), List.of(item("a", UKR, 45, 4), item("b", MATH, 45, 4)), LIMITS);
        assertThat(plan.slots()).extracting(Slot::type).containsOnly(SlotType.TASK_WORK);
        assertThat(plan.slots().get(1).start()).isEqualTo(later.start());
    }

    // ------------------------------------------------------------------ properties

    private final Random random = new Random(20261223);

    @RepeatedTest(300)
    void noOverlapNoWindowBreachNoLimitBreach() {
        Limits limits = new Limits(20 + random.nextInt(60), 10 + random.nextInt(15), 30 + random.nextInt(300));
        List<Window> windows = new ArrayList<>();
        for (int d = 0; d < 1 + random.nextInt(5); d++) {
            Instant dayStart = T0.plus(Duration.ofDays(d));
            Instant cursor = dayStart.plus(Duration.ofMinutes(random.nextInt(60)));
            for (int w = 0; w < 1 + random.nextInt(3); w++) {
                int len = 15 + random.nextInt(240);
                windows.add(new Window(D1.plusDays(d), cursor, cursor.plus(Duration.ofMinutes(len))));
                cursor = cursor.plus(Duration.ofMinutes(len + random.nextInt(90)));
            }
        }
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < random.nextInt(25); i++)
            items.add(new Item(
                    UUID.randomUUID(),
                    random.nextBoolean() ? UKR : MATH,
                    5 + random.nextInt(90),
                    random.nextInt(5),
                    random.nextBoolean() ? null : T0.plus(Duration.ofHours(random.nextInt(200))),
                    T0.minus(Duration.ofMinutes(random.nextInt(10_000)))));

        var plan = PlanAllocator.allocate(windows, items, limits);

        List<Slot> slots =
                plan.slots().stream().sorted(Comparator.comparing(Slot::start)).toList();
        for (int i = 1; i < slots.size(); i++)
            assertThat(slots.get(i).start()).isAfterOrEqualTo(slots.get(i - 1).end()); // no overlap
        for (Slot s : slots) // inside one window (P1, P4)
        assertThat(windows)
                    .anyMatch(w -> !s.start().isBefore(w.start()) && !s.end().isAfter(w.end()));
        // every task at most once, all accounted for
        List<UUID> placed = slots.stream()
                .filter(s -> s.type() == SlotType.TASK_WORK)
                .map(Slot::taskId)
                .toList();
        assertThat(placed).doesNotHaveDuplicates();
        assertThat(placed.size() + plan.unscheduled().size()).isEqualTo(items.size());
        // continuous work never passes the limit; breaks are full length
        long run = 0;
        Instant lastEnd = null;
        for (Slot s : slots) {
            if (s.type() == SlotType.BREAK) {
                assertThat(Duration.between(s.start(), s.end()).toMinutes()).isEqualTo(limits.breakMinutes());
                run = 0;
            } else {
                if (lastEnd != null && Duration.between(lastEnd, s.start()).toMinutes() >= limits.breakMinutes())
                    run = 0;
                run += Duration.between(s.start(), s.end()).toMinutes();
                assertThat(run).isLessThanOrEqualTo(limits.maxContinuousMinutes());
            }
            lastEnd = s.end();
        }
        // the daily cap
        for (Window w : windows) {
            long day = slots.stream()
                    .filter(s -> s.type() == SlotType.TASK_WORK)
                    .filter(s -> windows.stream()
                            .anyMatch(x -> x.day().equals(w.day())
                                    && !s.start().isBefore(x.start())
                                    && !s.end().isAfter(x.end())))
                    .mapToLong(s -> Duration.between(s.start(), s.end()).toMinutes())
                    .sum();
            assertThat(day).isLessThanOrEqualTo(limits.dailyCapMinutes());
        }
    }
}
