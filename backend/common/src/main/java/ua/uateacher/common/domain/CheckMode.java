package ua.uateacher.common.domain;

/** How an item is checked: by code, by the evaluator model, or both. */
public enum CheckMode {
    DETERMINISTIC,
    AI,
    HYBRID
}
