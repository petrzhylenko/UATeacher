package ua.uateacher.integration.llm;

import java.util.UUID;

/** A model call that produced no usable result. */
public class AiException extends RuntimeException {
    public enum Reason {
        /** Provider unreachable, rate-limited or overloaded: worth retrying later (S-05.4). */
        UNAVAILABLE,
        /** The model declined (refusal stop reason), also after any server-side fallback. */
        REFUSED,
        /** Output failed schema validation twice (FAILED_TECHNICAL, D-61). */
        INVALID_OUTPUT,
        /** Any other provider error. */
        ERROR
    }

    private final Reason reason;
    private final UUID invocationId;

    public AiException(Reason reason, String message, UUID invocationId, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.invocationId = invocationId;
    }

    public Reason reason() {
        return reason;
    }

    public UUID invocationId() {
        return invocationId;
    }

    public boolean retryable() {
        return reason == Reason.UNAVAILABLE;
    }
}
