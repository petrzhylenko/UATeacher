package ua.uateacher.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ua.uateacher.common.domain.PlanTrigger;
import ua.uateacher.contract.model.PlanRunResponse;
import ua.uateacher.contract.model.ScheduleResponse;
import ua.uateacher.contract.student.model.ScheduleItemResponse;

/** Planner v1 (ARCH-01 §9, E-15 first cut): deterministic, idempotent per inputs (P3), never rewrites the past (P2). */
public interface PlannerService {
    /** Plans the student's horizon in the caller's household context; returns the run (an earlier one when P3 holds). */
    PlanRunResponse run(UUID studentId, PlanTrigger trigger, UUID triggerRef);

    /** The parent's manual replan. */
    PlanRunResponse runForParent(UUID studentId);

    /** Runs triggered by events, deduplicated per message. */
    void onTrigger(UUID messageId, UUID studentId, PlanTrigger trigger, UUID triggerRef);

    /** The nightly run for every student. */
    int runNightly();

    PlanRunResponse get(UUID planRunId);

    ScheduleResponse schedule(UUID studentId, LocalDate from, LocalDate to);

    List<ScheduleItemResponse> studentSchedule(LocalDate from, LocalDate to);
}
