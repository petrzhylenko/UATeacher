package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AvailabilityKind;
import ua.uateacher.common.domain.EnrollmentStatus;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.common.domain.PlanAllocator;
import ua.uateacher.common.domain.PlanRunStatus;
import ua.uateacher.common.domain.PlanTrigger;
import ua.uateacher.common.domain.ScheduleItemStatus;
import ua.uateacher.common.domain.ScheduleItemType;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskOrigin;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.CoverageResponse;
import ua.uateacher.contract.model.PlanRunResponse;
import ua.uateacher.contract.model.ScheduleResponse;
import ua.uateacher.contract.model.TaskGenerationRequest;
import ua.uateacher.contract.student.model.ScheduleItemResponse;
import ua.uateacher.messaging.producer.PlanningEventProducer;
import ua.uateacher.persistence.jpa.entity.AvailabilityWindow;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.KnowledgeMapCell;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.PlanRun;
import ua.uateacher.persistence.jpa.entity.ScheduleItem;
import ua.uateacher.persistence.jpa.entity.StudentCompetency;
import ua.uateacher.persistence.jpa.entity.StudentProfile;
import ua.uateacher.persistence.jpa.entity.SubjectBoard;
import ua.uateacher.persistence.jpa.entity.TaskCompetencyRef;
import ua.uateacher.persistence.jpa.repository.AvailabilityWindowRepository;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.GenerationRequestRepository;
import ua.uateacher.persistence.jpa.repository.KnowledgeMapRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.PlanRunRepository;
import ua.uateacher.persistence.jpa.repository.ScheduleItemRepository;
import ua.uateacher.persistence.jpa.repository.StudentCompetencyRepository;
import ua.uateacher.persistence.jpa.repository.StudentProfileRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.SubjectBoardRepository;
import ua.uateacher.service.DeviceLimitsPort;
import ua.uateacher.service.GatingService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.PlannerService;
import ua.uateacher.service.TaskGenerationService;
import ua.uateacher.service.TaskTransitionService;
import ua.uateacher.service.config.properties.PlanningProperties;
import ua.uateacher.service.mapper.PlanningMapper;

/**
 * Planner v1 (ARCH-01 §9, D-108). One run per student at a time (advisory lock), in one transaction:
 *
 * <ol>
 *   <li>past PLANNED items become COMPLETED (break, or its task reached REVIEW/DONE) or MISSED (P2);
 *   <li>inputs are gathered and hashed; an unchanged hash returns the previous run (P3);
 *   <li>future unlocked PLANNED items are CANCELLED and the open tasks are allocated again by {@link PlanAllocator};
 *   <li>a BACKLOG task that gets time moves to TO_DO when gating allows (T-15.2.4);
 *   <li>gaps and decaying competencies with no open task get one requested from the teacher agent (P8);
 *   <li>program coverage is computed per enrollment (P5); events go through the outbox.
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PlannerServiceImpl implements PlannerService {
    public static final String ALGORITHM_VERSION = "planner-v1";
    static final String CONSUMER = "planning.triggers";
    static final ZoneId ZONE = ZoneId.of("Europe/Kyiv");
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Set<TaskStatus> OPEN =
            EnumSet.of(TaskStatus.BACKLOG, TaskStatus.TO_DO, TaskStatus.IN_PROGRESS, TaskStatus.REWORK);
    private static final Set<TaskStatus> FINISHED = EnumSet.of(TaskStatus.REVIEW, TaskStatus.DONE);
    private static final int DEFAULT_DAILY_CAP = 180;
    private static final double DEVIATION = 0.2;

    private final PlanRunRepository runs;
    private final ScheduleItemRepository items;
    private final LearningTaskRepository tasks;
    private final SubjectBoardRepository boards;
    private final AvailabilityWindowRepository availability;
    private final StudentProfileRepository profiles;
    private final StudentRepository students;
    private final EnrollmentRepository enrollments;
    private final StudentCompetencyRepository projection;
    private final KnowledgeMapRepository maps;
    private final LearningMaterialRepository materials;
    private final GenerationRequestRepository generationRequests;
    private final DeviceLimitsPort deviceLimits;
    private final GatingService gating;
    private final TaskGenerationService generation;
    private final TaskTransitionService transitions;
    private final InboxService inbox;
    private final PlanningEventProducer events;
    private final PlanningMapper mapper;
    private final PlanningProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    // ------------------------------------------------------------------ entry points

    @Override
    @Transactional
    public PlanRunResponse runForParent(UUID studentId) {
        students.findByIdAndHouseholdId(studentId, RequestContext.householdId()).orElseThrow(() -> notFound("Student"));
        return run(studentId, PlanTrigger.PARENT_COMMAND, null);
    }

    @Override
    @Transactional
    public void onTrigger(UUID messageId, UUID studentId, PlanTrigger trigger, UUID triggerRef) {
        if (!inbox.firstTime(CONSUMER, messageId)) return;
        if (students.findByIdAndHouseholdId(studentId, RequestContext.householdId())
                .isEmpty()) {
            log.debug("Planner trigger {} for an unknown student: skipped", messageId);
            return;
        }
        run(studentId, trigger, triggerRef);
    }

    @Override
    public int runNightly() {
        int count = 0;
        for (var s : students.findAll()) {
            try {
                RequestContext.runAs(
                        new RequestContext.Context(Actor.system("planner"), s.getHouseholdId(), Ids.next()),
                        () -> tx.executeWithoutResult(t -> run(s.getId(), PlanTrigger.NIGHTLY, null)));
                count++;
            } catch (RuntimeException e) {
                log.error("Nightly plan failed for student {}", s.getId(), e);
            }
        }
        return count;
    }

    // ------------------------------------------------------------------ the run

    @Override
    @Transactional
    public PlanRunResponse run(UUID studentId, PlanTrigger trigger, UUID triggerRef) {
        UUID householdId = RequestContext.householdId();
        runs.lockStudent(studentId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(ZONE).toLocalDate();
        Instant horizonFrom = ceilTo5(now);
        Instant horizonTo = today.plusDays(props.horizon()).atStartOfDay(ZONE).toInstant();

        int missed = settlePast(studentId, now);

        // ---- inputs
        Map<UUID, UUID> subjectByBoard = boards.findByStudent(studentId).stream()
                .collect(Collectors.toMap(SubjectBoard::getId, SubjectBoard::getSubjectId));
        List<LearningTask> open = tasks.findByStudent(householdId, studentId).stream()
                .filter(t -> OPEN.contains(t.getStatus()))
                .sorted(Comparator.comparing(LearningTask::getId))
                .toList();
        Set<UUID> decaying = projection.findByStudentIdAndDecayingTrue(studentId).stream()
                .map(StudentCompetency::getCompetencyId)
                .collect(Collectors.toSet());
        List<ScheduleItem> current =
                items.findByStudentIdAndStatusOrderByStartsAt(studentId, ScheduleItemStatus.PLANNED);
        // an item under way keeps its time: planning starts after it
        Instant busyUntil = current.stream()
                .filter(i -> !i.getStartsAt().isAfter(now) && i.getEndsAt().isAfter(now))
                .map(ScheduleItem::getEndsAt)
                .max(Comparator.naturalOrder())
                .orElse(horizonFrom);
        Instant start = busyUntil.isAfter(horizonFrom) ? busyUntil : horizonFrom;

        int cap = profiles.findById(studentId)
                .map(StudentProfile::getDailyLearningCapMin)
                .orElse(DEFAULT_DAILY_CAP);
        DeviceLimitsPort.DayLimits limitsToday = deviceLimits.limits(studentId, today);
        var limits = new PlanAllocator.Limits(limitsToday.maxContinuousMinutes(), limitsToday.breakMinutes(), cap);
        List<PlanAllocator.Window> windows = windows(studentId, today, start, horizonTo);
        Map<LocalDate, Integer> used = Map.of(today, workedToday(studentId, today, now));

        List<PlanAllocator.Item> candidates = new ArrayList<>();
        List<LearningTask> backlogBlocked = new ArrayList<>();
        for (LearningTask t : open) {
            if (t.getStatus() == TaskStatus.BACKLOG) {
                var check = gating.check(studentId, competencyIds(t));
                if (!check.canStart()) {
                    backlogBlocked.add(t);
                    continue;
                }
            }
            candidates.add(new PlanAllocator.Item(
                    t.getId(),
                    subjectByBoard.get(t.getBoardId()),
                    minutes(t.getEstimatedMinutes()),
                    priority(t, now, horizonTo, decaying),
                    t.getDeadline(),
                    t.getCreatedAt()));
        }

        String hash = hash(today, limits, windows, used, candidates, backlogBlocked);
        Optional<PlanRun> last =
                runs.findFirstByStudentIdAndStatusOrderByStartedAtDesc(studentId, PlanRunStatus.COMPLETED);
        if (missed == 0 && last.isPresent() && hash.equals(last.get().getInputsHash())) {
            log.debug(
                    "Planner inputs unchanged for student {}: run {} stands (P3)",
                    studentId,
                    last.get().getId());
            // the run stands, but supply still looks: lessons approved since, or a failed request of yesterday, are
            // not in the inputs hash; a generated task triggers the next run (TASK_CREATED)
            int requested = 0;
            if (props.supplyOn()) {
                requested = supply(householdId, studentId, open, now).size();
                if (requested > 0)
                    log.info("Planner requested {} task(s) for student {} with inputs unchanged", requested, studentId);
            }
            return mapper.unchanged(last.get(), requested);
        }

        // ---- plan
        PlanRun run = runs.saveAndFlush(PlanRun.builder()
                .id(Ids.next())
                .householdId(householdId)
                .studentId(studentId)
                .trigger(trigger)
                .triggerRef(triggerRef)
                .inputsHash(hash)
                .algorithmVersion(ALGORITHM_VERSION)
                .horizonFrom(start)
                .horizonTo(horizonTo.isAfter(start) ? horizonTo : start.plus(Duration.ofMinutes(1)))
                .status(PlanRunStatus.RUNNING)
                .summary(JSON.createObjectNode())
                .startedAt(now)
                .build());
        for (ScheduleItem i : current)
            if (i.getStartsAt().isAfter(now) && !i.isLockedByParent()) {
                i.setStatus(ScheduleItemStatus.CANCELLED);
                items.save(i);
            }
        items.flush();

        for (LearningTask t : backlogBlocked) {
            transitions.transition(t, TaskStatus.BLOCKED, Actor.system("planner"), TransitionReason.GATING_BLOCK, null);
            gating.reportGaps(
                    studentId, gating.check(studentId, competencyIds(t)).unmet());
        }

        PlanAllocator.Plan plan = PlanAllocator.allocate(windows, candidates, limits, used);
        Map<UUID, LearningTask> byId =
                open.stream().collect(Collectors.toMap(LearningTask::getId, Function.identity()));
        Map<UUID, UUID> missedToLink = missedToLink(studentId, byId.keySet());
        int created = 0;
        for (PlanAllocator.Slot s : plan.slots()) {
            items.save(ScheduleItem.builder()
                    .id(Ids.next())
                    .householdId(householdId)
                    .studentId(studentId)
                    .itemType(
                            s.type() == PlanAllocator.SlotType.BREAK
                                    ? ScheduleItemType.BREAK
                                    : ScheduleItemType.TASK_WORK)
                    .subjectId(s.subjectId())
                    .taskId(s.taskId())
                    .startsAt(s.start())
                    .endsAt(s.end())
                    .status(ScheduleItemStatus.PLANNED)
                    .rescheduledFromId(Objects.isNull(s.taskId()) ? null : missedToLink.remove(s.taskId()))
                    .createdByPlanRunId(run.getId())
                    .build());
            created++;
            if (Objects.nonNull(s.taskId())) {
                LearningTask t = byId.get(s.taskId());
                if (t.getStatus() == TaskStatus.BACKLOG)
                    transitions.transition(
                            t, TaskStatus.TO_DO, Actor.system("planner"), TransitionReason.SCHEDULED, null);
            }
        }

        List<ObjectNode> supplied = props.supplyOn() ? supply(householdId, studentId, open, now) : List.of();
        List<CoverageResponse> coverage = coverage(householdId, studentId, today);
        boolean deviation = coverage.stream().anyMatch(CoverageResponse::deviation);

        ObjectNode summary = JSON.createObjectNode();
        summary.put("itemsCreated", created);
        summary.put("missedItems", missed);
        ArrayNode unscheduled = summary.putArray("unscheduledTaskIds");
        plan.unscheduled().forEach(id -> unscheduled.add(id.toString()));
        summary.putArray("supply").addAll(supplied);
        summary.set("coverage", JSON.valueToTree(coverage));
        run.setSummary(summary);
        run.setStatus(PlanRunStatus.COMPLETED);
        run.setFinishedAt(clock.instant());
        runs.save(run);

        events.planGenerated(
                run.getId(), studentId, run.getHorizonFrom(), run.getHorizonTo(), trigger.name(), deviation, created);
        List<LocalDate> dates =
                today.datesUntil(today.plusDays(props.horizon())).toList();
        events.scheduleUpdated(studentId, dates, run.getId());
        log.info(
                "Plan run {} ({}) for student {}: {} item(s), {} unscheduled, {} missed, {} supply request(s)",
                run.getId(),
                trigger,
                studentId,
                created,
                plan.unscheduled().size(),
                missed,
                supplied.size());
        return mapper.run(run);
    }

    /** P2: a past PLANNED item is settled, never moved. */
    private int settlePast(UUID studentId, Instant now) {
        int missed = 0;
        for (ScheduleItem i : items.findByStudentIdAndStatusOrderByStartsAt(studentId, ScheduleItemStatus.PLANNED)) {
            if (i.getEndsAt().isAfter(now)) continue;
            boolean done = i.getItemType() == ScheduleItemType.BREAK
                    || (Objects.nonNull(i.getTaskId())
                            && tasks.findById(i.getTaskId())
                                    .map(t -> FINISHED.contains(t.getStatus()))
                                    .orElse(false));
            i.setStatus(done ? ScheduleItemStatus.COMPLETED : ScheduleItemStatus.MISSED);
            items.save(i);
            if (!done) missed++;
        }
        return missed;
    }

    /** For each open task whose latest item was MISSED and is not yet rescheduled: that item (T-15.2.5). */
    private Map<UUID, UUID> missedToLink(UUID studentId, Set<UUID> taskIds) {
        if (taskIds.isEmpty()) return new HashMap<>();
        Map<UUID, UUID> link = new HashMap<>();
        Set<UUID> linked = items
                .findForTasks(studentId, EnumSet.complementOf(EnumSet.of(ScheduleItemStatus.CANCELLED)), taskIds)
                .stream()
                .map(ScheduleItem::getRescheduledFromId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (ScheduleItem m : items.findForTasks(studentId, EnumSet.of(ScheduleItemStatus.MISSED), taskIds))
            if (!linked.contains(m.getId())) link.putIfAbsent(m.getTaskId(), m.getId()); // newest first
        return link;
    }

    /** Minutes of task work already behind the student today (counts toward the daily cap). */
    private int workedToday(UUID studentId, LocalDate today, Instant now) {
        Instant dayStart = today.atStartOfDay(ZONE).toInstant();
        return items.findBetween(studentId, dayStart, now).stream()
                .filter(i -> i.getItemType() == ScheduleItemType.TASK_WORK)
                .filter(i ->
                        i.getStatus() == ScheduleItemStatus.COMPLETED || i.getStatus() == ScheduleItemStatus.PLANNED)
                .mapToInt(i -> (int) Duration.between(
                                i.getStartsAt().isBefore(dayStart) ? dayStart : i.getStartsAt(),
                                i.getEndsAt().isAfter(now) ? now : i.getEndsAt())
                        .toMinutes())
                .sum();
    }

    /**
     * Allowed intervals per day: the device window ∩ the student's LEARNING_AVAILABLE windows (the whole device window
     * when none are set, P5) minus UNAVAILABLE windows, from {@code start} to {@code end}.
     */
    private List<PlanAllocator.Window> windows(UUID studentId, LocalDate today, Instant start, Instant end) {
        List<AvailabilityWindow> all = availability.findByStudentIdOrderByWeekdayAscStartTimeAsc(studentId);
        List<PlanAllocator.Window> out = new ArrayList<>();
        for (LocalDate d = today; d.atStartOfDay(ZONE).toInstant().isBefore(end); d = d.plusDays(1)) {
            LocalDate day = d;
            DeviceLimitsPort.DayLimits dl = deviceLimits.limits(studentId, day);
            int weekday = day.getDayOfWeek().getValue();
            List<AvailabilityWindow> valid = all.stream()
                    .filter(w -> w.getWeekday() == weekday)
                    .filter(w -> Objects.isNull(w.getValidFrom()) || !day.isBefore(w.getValidFrom()))
                    .filter(w -> Objects.isNull(w.getValidTo()) || !day.isAfter(w.getValidTo()))
                    .toList();
            List<LocalTime[]> free = new ArrayList<>();
            List<AvailabilityWindow> learning = valid.stream()
                    .filter(w -> w.getKind() == AvailabilityKind.LEARNING_AVAILABLE)
                    .toList();
            boolean anyLearningSet = all.stream().anyMatch(w -> w.getKind() == AvailabilityKind.LEARNING_AVAILABLE);
            if (!anyLearningSet) free.add(new LocalTime[] {dl.windowStart(), dl.windowEnd()});
            for (AvailabilityWindow w : learning) {
                LocalTime s = max(w.getStartTime(), dl.windowStart());
                LocalTime e = min(w.getEndTime(), dl.windowEnd());
                if (s.isBefore(e)) free.add(new LocalTime[] {s, e});
            }
            for (AvailabilityWindow u : valid)
                if (u.getKind() == AvailabilityKind.UNAVAILABLE)
                    free = subtract(free, u.getStartTime(), u.getEndTime());
            for (LocalTime[] f : free) {
                Instant s = day.atTime(f[0]).atZone(ZONE).toInstant();
                Instant e = day.atTime(f[1]).atZone(ZONE).toInstant();
                if (s.isBefore(start)) s = start;
                if (e.isAfter(end)) e = end;
                if (Duration.between(s, e).toMinutes() >= 5) out.add(new PlanAllocator.Window(day, s, e));
            }
        }
        return out;
    }

    private static List<LocalTime[]> subtract(List<LocalTime[]> free, LocalTime from, LocalTime to) {
        List<LocalTime[]> out = new ArrayList<>();
        for (LocalTime[] f : free) {
            if (!to.isAfter(f[0]) || !from.isBefore(f[1])) {
                out.add(f);
                continue;
            }
            if (from.isAfter(f[0])) out.add(new LocalTime[] {f[0], from});
            if (to.isBefore(f[1])) out.add(new LocalTime[] {to, f[1]});
        }
        return out;
    }

    /** ARCH-01 §9: gap on a prerequisite (remedial) > overdue > deadline in the horizon > decaying review > new. */
    static int priority(LearningTask t, Instant now, Instant horizonEnd, Set<UUID> decaying) {
        if (t.getOrigin() == TaskOrigin.REMEDIAL) return 0;
        if (Objects.nonNull(t.getDeadline()) && t.getDeadline().isBefore(now)) return 1;
        if (Objects.nonNull(t.getDeadline()) && t.getDeadline().isBefore(horizonEnd)) return 2;
        if (t.getCompetencies().stream().anyMatch(c -> decaying.contains(c.getCompetencyId()))) return 3;
        return 4;
    }

    private static int minutes(int estimated) {
        int m = Math.max(10, estimated);
        return (m + 4) / 5 * 5;
    }

    private static List<UUID> competencyIds(LearningTask t) {
        return t.getCompetencies().stream()
                .map(TaskCompetencyRef::getCompetencyId)
                .toList();
    }

    // ------------------------------------------------------------------ supply (P8)

    /**
     * A GAP or DECAYING competency of an enrolled subject with no open task gets a task requested from the teacher
     * agent on its first linked lesson: remedial (difficulty 2) for gaps first, then reviews. At most {@code
     * maxSupplyPerRun} per run, and never twice for the same lesson within a day (a failing generation is not retried
     * at every run).
     */
    private List<ObjectNode> supply(UUID householdId, UUID studentId, List<LearningTask> open, Instant now) {
        Set<UUID> covered = open.stream()
                .flatMap(t -> t.getCompetencies().stream())
                .map(TaskCompetencyRef::getCompetencyId)
                .collect(Collectors.toSet());
        List<KnowledgeMapCell> cells = maps.findMap(householdId, studentId, null);
        List<KnowledgeMapCell> needs = new ArrayList<>();
        cells.stream().filter(c -> c.getLevel() == MasteryLevel.GAP).forEach(needs::add);
        cells.stream()
                .filter(c -> c.isDecaying() && c.getLevel() != MasteryLevel.GAP)
                .forEach(needs::add);
        List<ObjectNode> out = new ArrayList<>();
        for (KnowledgeMapCell c : needs) {
            if (out.size() >= props.supplyLimit()) break;
            if (covered.contains(c.getCompetencyId())) continue;
            Optional<LearningMaterial> lesson =
                    materials.lessonsFor(householdId, c.getSubjectId(), c.getCompetencyId()).stream()
                            .findFirst();
            if (lesson.isEmpty()) continue;
            if (generationRequests.requestedSince(studentId, lesson.get().getId(), now.minus(Duration.ofDays(1))))
                continue;
            boolean gap = c.getLevel() == MasteryLevel.GAP;
            try {
                UUID requestId = generation.requestForPlanner(
                        studentId,
                        new TaskGenerationRequest(
                                c.getEnrollmentId(), lesson.get().getId(), gap ? 2 : 3, TaskMode.TRAINER),
                        gap ? TaskOrigin.REMEDIAL : TaskOrigin.PLANNER);
                ObjectNode n = JSON.createObjectNode()
                        .put("competencyId", c.getCompetencyId().toString())
                        .put("lessonMaterialId", lesson.get().getId().toString())
                        .put("generationRequestId", requestId.toString())
                        .put("reason", gap ? "GAP" : "DECAY_REVIEW");
                out.add(n);
                covered.add(c.getCompetencyId());
            } catch (RuntimeException e) {
                log.warn("Planner could not request a task for competency {}", c.getCompetencyId(), e);
            }
        }
        newMaterial(householdId, studentId, open, cells, out);
        return out;
    }

    /**
     * New material (T-15.2.6, ARCH-01 §9, P5): an ACTIVE enrollment with fewer than {@code openTaskTarget} open tasks
     * (counting requests still being generated) gets a task requested on its next lesson in textbook order, the
     * enrollment's textbook first, that teaches a competency still below PROFICIENT and has no request yet that did
     * not fail (a failed one waits a day). Gaps and reviews come first; all share {@code maxSupplyPerRun}.
     */
    private void newMaterial(
            UUID householdId,
            UUID studentId,
            List<LearningTask> open,
            List<KnowledgeMapCell> cells,
            List<ObjectNode> out) {
        Map<UUID, Set<UUID>> toLearn = new HashMap<>();
        for (KnowledgeMapCell c : cells)
            if (c.getLevel() != MasteryLevel.PROFICIENT && c.getLevel() != MasteryLevel.MASTERED)
                toLearn.computeIfAbsent(c.getEnrollmentId(), k -> new HashSet<>())
                        .add(c.getCompetencyId());
        Instant dayAgo = clock.instant().minus(Duration.ofDays(1));
        for (Enrollment e : enrollments.findByStudentId(studentId)) {
            if (out.size() >= props.supplyLimit()) return;
            if (e.getStatus() != EnrollmentStatus.ACTIVE) continue;
            Set<UUID> needed = toLearn.getOrDefault(e.getId(), Set.of());
            if (needed.isEmpty()) continue;
            long have = open.stream()
                            .filter(t -> e.getId().equals(t.getEnrollmentId()))
                            .count()
                    + generationRequests.countPending(e.getId());
            for (LearningMaterial lesson :
                    materials.lessonsInOrder(householdId, e.getSubjectId(), e.getGrade(), e.getTextbookDocumentId())) {
                if (have >= props.openTarget() || out.size() >= props.supplyLimit()) break;
                if (lesson.getCompetencies().stream().noneMatch(c -> needed.contains(c.getId()))) continue;
                if (generationRequests.hasLiveOrDone(studentId, lesson.getId())
                        || generationRequests.requestedSince(studentId, lesson.getId(), dayAgo)) continue;
                try {
                    UUID requestId = generation.requestForPlanner(
                            studentId,
                            new TaskGenerationRequest(e.getId(), lesson.getId(), 3, TaskMode.TRAINER),
                            TaskOrigin.PLANNER);
                    out.add(JSON.createObjectNode()
                            .put("lessonMaterialId", lesson.getId().toString())
                            .put("generationRequestId", requestId.toString())
                            .put("reason", "NEW_MATERIAL"));
                    have++;
                } catch (RuntimeException ex) {
                    log.warn("Planner could not request a task for lesson {}", lesson.getId(), ex);
                }
            }
        }
    }

    // ------------------------------------------------------------------ coverage (P5)

    /**
     * Per enrollment: competencies at PROFICIENT or above against the share of the academic year passed (1 September
     * to 31 May until the calendar exists, S-15.1); a lag over 20 points is a deviation.
     */
    private List<CoverageResponse> coverage(UUID householdId, UUID studentId, LocalDate today) {
        Map<UUID, Enrollment> byId = enrollments.findByStudentId(studentId).stream()
                .collect(Collectors.toMap(Enrollment::getId, Function.identity()));
        Map<UUID, List<KnowledgeMapCell>> byEnrollment = new LinkedHashMap<>();
        for (KnowledgeMapCell c : maps.findMap(householdId, studentId, null))
            byEnrollment
                    .computeIfAbsent(c.getEnrollmentId(), k -> new ArrayList<>())
                    .add(c);
        List<CoverageResponse> out = new ArrayList<>();
        byEnrollment.forEach((enrollmentId, cells) -> {
            Enrollment e = byId.get(enrollmentId);
            int startYear = Integer.parseInt(e.getAcademicYear().substring(0, 4));
            LocalDate from = LocalDate.of(startYear, 9, 1);
            LocalDate to = LocalDate.of(startYear + 1, 5, 31);
            double year = Math.clamp(
                    (double) ChronoUnit.DAYS.between(from, today) / ChronoUnit.DAYS.between(from, to), 0.0, 1.0);
            long proficient = cells.stream()
                    .filter(c -> c.getLevel() == MasteryLevel.PROFICIENT || c.getLevel() == MasteryLevel.MASTERED)
                    .count();
            double share = (double) proficient / cells.size();
            out.add(new CoverageResponse(
                    enrollmentId,
                    cells.getFirst().getSubjectId(),
                    cells.getFirst().getSubjectName(),
                    cells.size(),
                    (int) proficient,
                    (int) cells.stream()
                            .filter(c -> c.getLevel() == MasteryLevel.MASTERED)
                            .count(),
                    (int) cells.stream()
                            .filter(c -> c.getLevel() == MasteryLevel.GAP)
                            .count(),
                    (int) cells.stream()
                            .filter(c -> c.getLevel() == MasteryLevel.NOT_ASSESSED)
                            .count(),
                    java.math.BigDecimal.valueOf(Math.round(year * 1000) / 1000.0),
                    java.math.BigDecimal.valueOf(Math.round(share * 1000) / 1000.0),
                    (int) Math.max(0, (ChronoUnit.DAYS.between(today, to) + 6) / 7),
                    year - share > DEVIATION));
        });
        return out;
    }

    // ------------------------------------------------------------------ hashing (P3)

    private static String hash(
            LocalDate today,
            PlanAllocator.Limits limits,
            List<PlanAllocator.Window> windows,
            Map<LocalDate, Integer> used,
            List<PlanAllocator.Item> candidates,
            List<LearningTask> backlogBlocked) {
        StringBuilder b = new StringBuilder(ALGORITHM_VERSION)
                .append('|')
                .append(today)
                .append('|')
                .append(limits);
        // windows by day and wall time, so the passing minutes of today do not change the hash
        windows.stream()
                .map(w -> w.day() + "@" + w.end())
                .forEach(w -> b.append('|').append(w));
        b.append('|').append(used.getOrDefault(today, 0));
        candidates.stream()
                .sorted(Comparator.comparing(PlanAllocator.Item::taskId))
                .forEach(i -> b.append('|')
                        .append(i.taskId())
                        .append(':')
                        .append(i.minutes())
                        .append(':')
                        .append(i.priority())
                        .append(':')
                        .append(i.dueAt()));
        backlogBlocked.forEach(t -> b.append("|blocked:").append(t.getId()));
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256")
                            .digest(b.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Instant ceilTo5(Instant t) {
        Instant floor = t.truncatedTo(ChronoUnit.MINUTES);
        long minute = floor.atZone(ZONE).getMinute();
        long add = (5 - minute % 5) % 5;
        Instant r = floor.plus(Duration.ofMinutes(add));
        return r.isBefore(t) ? r.plus(Duration.ofMinutes(5)) : r;
    }

    private static LocalTime max(LocalTime a, LocalTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalTime min(LocalTime a, LocalTime b) {
        return a.isBefore(b) ? a : b;
    }

    // ------------------------------------------------------------------ reads

    @Override
    @Transactional(readOnly = true)
    public PlanRunResponse get(UUID planRunId) {
        return mapper.run(runs.findByIdAndHouseholdId(planRunId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Plan run")));
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleResponse schedule(UUID studentId, LocalDate from, LocalDate to) {
        students.findByIdAndHouseholdId(studentId, RequestContext.householdId()).orElseThrow(() -> notFound("Student"));
        List<ScheduleItem> found = between(studentId, from, to);
        return new ScheduleResponse(
                runs.findFirstByStudentIdAndStatusOrderByStartedAtDesc(studentId, PlanRunStatus.COMPLETED)
                        .map(mapper::run)
                        .orElse(null),
                found.stream().map(mapper::parentItem).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleItemResponse> studentSchedule(LocalDate from, LocalDate to) {
        return between(RequestContext.actor().uuid(), from, to).stream()
                .map(mapper::studentItem)
                .toList();
    }

    private List<ScheduleItem> between(UUID studentId, LocalDate from, LocalDate to) {
        LocalDate f =
                Objects.requireNonNullElse(from, clock.instant().atZone(ZONE).toLocalDate());
        LocalDate t = Objects.requireNonNullElse(to, f.plusDays(6));
        if (t.isBefore(f)) t = f;
        if (ChronoUnit.DAYS.between(f, t) > 62) t = f.plusDays(62);
        return items
                .findBetween(
                        studentId,
                        f.atStartOfDay(ZONE).toInstant(),
                        t.plusDays(1).atStartOfDay(ZONE).toInstant())
                .stream()
                .filter(i -> i.getStatus() != ScheduleItemStatus.CANCELLED)
                .toList();
    }
}
