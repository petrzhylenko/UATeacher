package ua.uateacher.common.domain;

/** Lifecycle of a diagnostic session (ARCH-02 §9). */
public enum DiagnosticStatus {
    IN_PROGRESS,
    COMPLETED,
    ABANDONED
}
