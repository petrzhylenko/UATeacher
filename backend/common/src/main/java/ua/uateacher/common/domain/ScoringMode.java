package ua.uateacher.common.domain;

/** Who scores a rubric criterion or an item (ARCH-01 §6.1): answer keys, the model, or a computation. */
public enum ScoringMode {
    DETERMINISTIC,
    AI,
    COMPUTED
}
