package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.persistence.jpa.entity.LearningTask;

/** W3: what a task blocked after three consecutive failures needs before it reopens. */
public interface RemediationService {

    /**
     * Picks the competencies to remediate (the unmet REQUIRED prerequisites, weakest first, else the task's own
     * competencies below PROFICIENT), stores them on the task and requests a remedial task for each one that has a
     * lesson in the task's subject. Runs in the caller's transaction.
     *
     * @return the remediated competency ids
     */
    List<UUID> onRemediationBlock(LearningTask task);

    /** Whether every remediated competency of a REMEDIATION-blocked task is now PROFICIENT or MASTERED. */
    boolean remediated(LearningTask task);
}
