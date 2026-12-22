package ua.uateacher.common.domain;

/** Lifecycle of an evaluation (ARCH-01 §6.1); the effective one of an attempt is its single COMPLETED evaluation. */
public enum EvaluationStatus {
    PENDING,
    COMPLETED,
    INCONCLUSIVE,
    FAILED_TECHNICAL,
    SUPERSEDED
}
