package ua.uateacher.messaging;

import java.util.Objects;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import ua.uateacher.common.security.RequestContext;

/** Listeners run their handler with the actor and household the message was published for. */
@UtilityClass
public class MessageContext {

    public static void runAs(IntegrationMessage m, Runnable handler) {
        UUID correlationId = Objects.requireNonNullElse(m.correlationId(), m.id());
        RequestContext.runAs(new RequestContext.Context(m.actor(), m.householdId(), correlationId), handler);
    }
}
