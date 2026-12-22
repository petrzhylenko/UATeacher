package ua.uateacher.common.domain;

/** Why a mastery snapshot was recorded (ARCH-02 §8). */
public enum MasteryChangeCause {
    EVIDENCE,
    DECAY_JOB,
    REBUILD,
    REVOCATION
}
