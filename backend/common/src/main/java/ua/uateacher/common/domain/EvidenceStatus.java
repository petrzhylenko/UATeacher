package ua.uateacher.common.domain;

/** A piece of competency evidence is ACTIVE until the evaluation it came from is superseded (K1). */
public enum EvidenceStatus {
    ACTIVE,
    REVOKED
}
