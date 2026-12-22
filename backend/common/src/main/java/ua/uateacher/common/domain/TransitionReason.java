package ua.uateacher.common.domain;

/** Reason recorded with each status change (ARCH-02 §10 task_status_history). */
public enum TransitionReason {
    CREATED,
    SCHEDULED,
    STARTED,
    SUBMITTED,
    EVAL_PASS,
    EVAL_FAIL,
    REMEDIATION_BLOCK,
    GATING_BLOCK,
    UNBLOCKED,
    REEVAL_PASS,
    REEVAL_FAIL,
    REPLAN_CANCEL,
    DEADLINE_RESCHEDULED
}
