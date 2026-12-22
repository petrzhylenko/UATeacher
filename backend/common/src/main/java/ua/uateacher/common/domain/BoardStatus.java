package ua.uateacher.common.domain;

/** A board becomes read-only when its subject ends (ARCH-01 §7.1). */
public enum BoardStatus {
    ACTIVE,
    READ_ONLY
}
