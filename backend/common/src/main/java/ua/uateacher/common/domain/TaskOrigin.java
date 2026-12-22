package ua.uateacher.common.domain;

/** Why a task exists (ARCH-01 §7.1). */
public enum TaskOrigin {
    PLANNER,
    REMEDIAL,
    DIAGNOSTIC_FOLLOWUP,
    PARENT_REQUEST
}
