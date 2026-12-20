package ua.uateacher.common.domain;

import java.util.Set;

/** Document version lifecycle (ARCH-01 §3.4): UPLOADED → PROCESSING → EXTRACTED → IN_REVIEW → ACTIVE. */
public enum DocumentVersionStatus {
    UPLOADED,
    PROCESSING,
    EXTRACTED,
    IN_REVIEW,
    ACTIVE,
    SUPERSEDED,
    FAILED;

    public boolean reviewable() {
        return this == EXTRACTED || this == IN_REVIEW;
    }

    public boolean canReprocess() {
        return Set.of(UPLOADED, EXTRACTED, IN_REVIEW, FAILED).contains(this);
    }
}
