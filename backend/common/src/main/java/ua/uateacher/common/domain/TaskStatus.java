package ua.uateacher.common.domain;

/** Board column of a learning task (ARCH-01 §7.2). */
public enum TaskStatus {
    BACKLOG,
    TO_DO,
    IN_PROGRESS,
    REVIEW,
    REWORK,
    DONE,
    BLOCKED,
    CANCELLED
}
