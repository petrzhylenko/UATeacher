package ua.uateacher.messaging;

import lombok.experimental.UtilityClass;

/** Message types (routing keys) of ARCH-07 §8. */
@UtilityClass
public class MessageTypes {
    /** Job: parse and extract one uploaded document version. */
    public static final String DOCUMENT_PROCESS = "content.document.process";
    /** Event: parsing and extraction finished; proposals await review. */
    public static final String DOCUMENT_VERSION_PROCESSED = "content.documentVersion.processed";
    /** Event: review completed and the version is the document's ACTIVE version. */
    public static final String DOCUMENT_VERSION_ACTIVATED = "content.documentVersion.activated";
    /** Event: processing failed. */
    public static final String DOCUMENT_VERSION_FAILED = "content.documentVersion.failed";
    /** Event: a curriculum version became ACTIVE. */
    public static final String CURRICULUM_VERSION_ACTIVATED = "curriculum.version.activated";
    /** Event: an ACTIVE curriculum version was replaced. */
    public static final String CURRICULUM_VERSION_RETIRED = "curriculum.version.retired";
    /** Event: an enrollment was created pending, started, or ended (ARCH-07 §7.2). */
    public static final String ENROLLMENT_CHANGED = "curriculum.enrollment.changed";
    /** Event: onboarding finished and the student exists (ARCH-07 §7.1). */
    public static final String STUDENT_ONBOARDED = "profile.student.onboarded";
    /** Event: a parent granted a consent for the student. */
    public static final String CONSENT_GRANTED = "profile.consent.granted";
    /** Job: generate one learning task for a generation request (ARCH-07 §9, P8). */
    public static final String TASK_GENERATE = "work.task.generate";
    /** Event: a task was created in BACKLOG (ARCH-07 §7). */
    public static final String TASK_CREATED = "work.task.created";
    /** Event: a task changed status (ARCH-07 §7). */
    public static final String TASK_STATUS_CHANGED = "work.task.statusChanged";
    /** Event: the student submitted an attempt; assessment evaluates it (ARCH-07 §7). */
    public static final String TASK_SUBMITTED = "work.task.submitted";
    /** Event: an evaluation finished with PASS or FAIL (D-48); work moves the task. */
    public static final String EVALUATION_COMPLETED = "assessment.evaluation.completed";
    /** Event: an evaluation could not decide (low confidence after recheck, or a technical failure). */
    public static final String EVALUATION_INCONCLUSIVE = "assessment.evaluation.inconclusive";
    /** Job: evaluate a submitted attempt again after a failed or inconclusive evaluation. */
    public static final String EVALUATION_RUN = "assessment.evaluation.run";
    /** Job: write the next item of a diagnostic session (S-07.6). */
    public static final String DIAGNOSTIC_ITEM_GENERATE = "assessment.diagnosticItem.generate";

    public static final String DIAGNOSTIC_COMPLETED = "assessment.diagnostic.completed";

    /** A competency's mastery level changed (ARCH-07). */
    public static final String MASTERY_CHANGED = "knowledge.mastery.changed";
    /** A competency became a gap. */
    public static final String GAP_DETECTED = "knowledge.gap.detected";
    /** A proficient or mastered competency is fading (retention below the threshold). */
    public static final String COMPETENCY_DECAYING = "knowledge.competency.decaying";
    /** The parent unblocked a competency despite unmet prerequisites (Q-A2). */
    public static final String GATING_OVERRIDE_CREATED = "knowledge.gatingOverride.created";
    /** A planner run produced a plan (ARCH-07). */
    public static final String PLAN_GENERATED = "planning.plan.generated";
    /** The student's schedule changed on the given dates. */
    public static final String SCHEDULE_UPDATED = "planning.schedule.updated";
}
