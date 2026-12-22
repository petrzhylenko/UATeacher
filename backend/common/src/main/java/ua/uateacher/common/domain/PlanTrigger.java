package ua.uateacher.common.domain;

/** What started a planner run (ARCH-01 §9 triggers). */
public enum PlanTrigger {
    MASTERY_CHANGED,
    GAP_DETECTED,
    COMPETENCY_DECAYING,
    TASK_CREATED,
    TASK_STATUS_CHANGED,
    PARENT_COMMAND,
    NIGHTLY
}
