package ua.uateacher.messaging;

import lombok.experimental.UtilityClass;

/** Exchange and queue names (ARCH-04 §6.3, ARCH-07 §6.2). Declared in {@code AmqpTopologyConfig}. */
@UtilityClass
public class Topology {
    public static final String EVENTS = "uat.events";
    public static final String JOBS = "uat.jobs";
    public static final String DLX = "uat.dlx";
    public static final String DLQ = "uat.dead-letters";

    /** Consumer queue of {@link MessageTypes#DOCUMENT_PROCESS}. */
    public static final String DOCUMENT_PROCESS_QUEUE = "content.document-process";

    /** Consumer queue of {@link MessageTypes#TASK_GENERATE}. */
    public static final String TASK_GENERATE_QUEUE = "work.task-generate";

    /** Work's consumer queue of {@link MessageTypes#EVALUATION_COMPLETED}. */
    public static final String WORK_EVALUATION_QUEUE = "work.evaluation-completed";

    /** Assessment's consumer queue of {@link MessageTypes#TASK_SUBMITTED}. */
    public static final String ASSESSMENT_SUBMITTED_QUEUE = "assessment.task-submitted";
    /** Queue of {@link MessageTypes#EVALUATION_RUN} jobs. */
    public static final String EVALUATION_RUN_QUEUE = "assessment.evaluation-run";
    /** Consumer queue of {@link MessageTypes#DIAGNOSTIC_ITEM_GENERATE}. */
    public static final String DIAGNOSTIC_GENERATE_QUEUE = "assessment.diagnostic-item-generate";
    /** Assessment's queue for {@link MessageTypes#ENROLLMENT_CHANGED}: a started enrollment starts its diagnostic (D-73). */
    public static final String ASSESSMENT_ENROLLMENT_QUEUE = "assessment.enrollment-changed";

    /** Events parents are told about (S-18.1): content to review, inconclusive evaluations, blocked tasks. */
    public static final String COMMS_NOTIFY_QUEUE = "comms.parent-notifications";

    /** Knowledge's consumer queue of {@link MessageTypes#EVALUATION_COMPLETED}; single active consumer (ARCH-07). */
    public static final String KNOWLEDGE_EVALUATION_QUEUE = "knowledge.evaluation-completed";
    /** Work's queue for re-checking gated tasks on mastery changes and overrides (ARCH-01 §5.3). */
    public static final String WORK_GATING_QUEUE = "work.gating-recheck";
    /** Planning's trigger queue (mastery, gaps, decay, task changes); single active consumer (ARCH-07). */
    public static final String PLANNING_TRIGGER_QUEUE = "planning.triggers";
}
