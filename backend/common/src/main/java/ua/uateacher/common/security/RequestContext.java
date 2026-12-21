package ua.uateacher.common.security;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import org.slf4j.MDC;
import ua.uateacher.common.domain.Actor;

/**
 * Actor, household and correlation id of the current request or job (X3, X4). Bound by the web filter or a
 * message listener with a Java 25 {@link ScopedValue}: the binding ends with the scope, so nothing leaks to a
 * pooled thread, and it is inherited by structured subtasks.
 */
@UtilityClass
public class RequestContext {
    public record Context(Actor actor, UUID householdId, UUID correlationId) {}

    /** The MDC key the log pattern prints ({@code logging.pattern.correlation}). */
    public static final String MDC_KEY = "correlationId";

    private static final ScopedValue<Context> CURRENT = ScopedValue.newInstance();

    public static Optional<Context> current() {
        return CURRENT.isBound() ? Optional.of(CURRENT.get()) : Optional.empty();
    }

    public static Context require() {
        return current().orElseThrow(() -> new IllegalStateException("No request context (actor/household) bound"));
    }

    public static Actor actor() {
        return require().actor();
    }

    public static UUID householdId() {
        return require().householdId();
    }

    public static UUID correlationId() {
        return current().map(Context::correlationId).orElse(null);
    }

    /** Runs the body with the context bound; its correlation id is also in the logging MDC meanwhile. */
    public static void runAs(Context context, Runnable body) {
        try (var mdc = mdc(context)) {
            ScopedValue.where(CURRENT, context).run(body);
        }
    }

    public static <T, X extends Throwable> T callAs(Context context, ScopedValue.CallableOp<T, X> body) throws X {
        try (var mdc = mdc(context)) {
            return ScopedValue.where(CURRENT, context).call(body);
        }
    }

    private static MDC.MDCCloseable mdc(Context context) {
        return MDC.putCloseable(
                MDC_KEY,
                Objects.isNull(context.correlationId())
                        ? null
                        : context.correlationId().toString());
    }
}
