package ua.uateacher.common.domain;

/** Kind of task item (ARCH-01 §7.1). */
public enum ItemType {
    FREE_TEXT,
    SINGLE_CHOICE,
    MULTI_CHOICE,
    FILL_BLANK,
    ORDERING,
    MATCHING,
    NUMERIC,
    DICTATION,
    VOICE_ANSWER,
    READ_ALOUD,
    PHOTO_WORK
}
