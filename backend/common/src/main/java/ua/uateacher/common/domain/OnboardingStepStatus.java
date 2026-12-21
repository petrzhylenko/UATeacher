package ua.uateacher.common.domain;

/** Status of one wizard step draft (ARCH-11 §4.2); invalid drafts are kept (D-76). */
public enum OnboardingStepStatus {
    NOT_STARTED,
    VALID,
    INVALID,
    SKIPPED
}
