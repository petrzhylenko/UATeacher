package ua.uateacher.common.domain;

/** Enrollment lifecycle (ARCH-11 §4.3): pending until the parent picks an active curriculum (D-72). */
public enum EnrollmentStatus {
    PENDING_CURRICULUM,
    ACTIVE,
    PAUSED,
    COMPLETED
}
