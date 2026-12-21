package ua.uateacher.common.domain;

/** Steps of the app part of onboarding (ARCH-11 §3), in wizard order; REVIEW has no data. */
public enum OnboardingStep {
    STUDENT,
    CREDENTIALS,
    SUBJECTS,
    AVAILABILITY,
    CONSENTS
}
