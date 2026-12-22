package ua.uateacher.common.domain;

/** State of a task generation request (D-103). */
public enum TaskGenerationStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED
}
