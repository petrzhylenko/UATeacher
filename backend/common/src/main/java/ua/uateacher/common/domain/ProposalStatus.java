package ua.uateacher.common.domain;

public enum ProposalStatus {
    PENDING,
    APPROVED,
    EDITED,
    REJECTED,
    APPLIED;

    public boolean accepted() {
        return this == APPROVED || this == EDITED;
    }
}
