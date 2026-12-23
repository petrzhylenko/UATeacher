package ua.uateacher.common.domain;

/** What an extraction proposal becomes once applied. */
public enum ProposalType {
    COMPETENCY,
    LEARNING_MATERIAL,
    /** A prerequisite link between two COMPETENCY proposals of the same run (D-118). */
    COMPETENCY_DEPENDENCY
}
