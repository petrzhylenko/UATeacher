package ua.uateacher.common.domain;

/** Life of a schedule item; past items are never rewritten (P2). */
public enum ScheduleItemStatus {
    PLANNED,
    IN_PROGRESS,
    COMPLETED,
    MISSED,
    RESCHEDULED,
    CANCELLED
}
