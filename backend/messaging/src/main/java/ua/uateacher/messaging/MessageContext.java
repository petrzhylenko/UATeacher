package ua.uateacher.messaging;

import java.util.UUID;
import ua.uateacher.common.security.RequestContext;

/** Listeners run their handler with the actor and household the message was published for. */
public final class MessageContext {
    private MessageContext() {}

    public static void runAs(IntegrationMessage m, Runnable handler) {
        UUID correlationId = m.correlationId() != null ? m.correlationId() : m.id();
        RequestContext.runAs(new RequestContext.Context(m.actor(), m.householdId(), correlationId), handler);
    }
}
