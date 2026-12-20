package ua.uateacher.messaging;

/** Exchange and queue names (ARCH-04 §6.3, ARCH-07 §6.2). Declared in {@code AmqpTopologyConfig}. */
public final class Topology {
    public static final String EVENTS = "uat.events";
    public static final String JOBS = "uat.jobs";
    public static final String DLX = "uat.dlx";
    public static final String DLQ = "uat.dead-letters";

    /** Consumer queue of {@link MessageTypes#DOCUMENT_PROCESS}. */
    public static final String DOCUMENT_PROCESS_QUEUE = "content.document-process";

    private Topology() {}
}
