package ua.uateacher.integration.llm;

import java.util.List;
import ua.uateacher.integration.llm.ContentPart;

/** Provider SPI behind the gateway (S-05.1). Implementations: Claude (SDK) and a fake for tests. */
public interface LlmProvider {
    String name();

    Response call(Request request);

    record Request(
            String model,
            String system,
            String featureContext,
            List<ContentPart> content,
            String outputSchemaJson,
            String effort,
            int maxTokens) {}

    record Response(
            String text,
            String stopReason,
            String refusalCategory,
            String servedModel,
            Long inputTokens,
            Long outputTokens,
            Long cacheReadTokens,
            Long cacheWriteTokens,
            String providerRequestId,
            boolean fallbackUsed) {}

    /** A failed call; {@code timeout} and {@code retryable} decide the logged status and the caller's next step. */
    class ProviderException extends RuntimeException {
        private final boolean timeout;
        private final boolean retryable;

        public ProviderException(String message, boolean timeout, boolean retryable, Throwable cause) {
            super(message, cause);
            this.timeout = timeout;
            this.retryable = retryable;
        }

        public boolean timeout() {
            return timeout;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
