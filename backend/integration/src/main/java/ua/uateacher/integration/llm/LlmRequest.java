package ua.uateacher.integration.llm;

import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Singular;

/**
 * One model call. The system prompt comes from the prompt registry ({@code promptName}/{@code promptVersion});
 * {@code featureContext} is the stable per-call-family layer (cached); {@code content} is the dynamic layer
 * with untrusted text already wrapped by {@link PromptGuard} (ARCH-09 §3, §7). If the registry entry names an
 * output schema, the result is structured and validated.
 */
@Builder
public record LlmRequest(
        Agent agent,
        String purpose,
        String promptName,
        String promptVersion,
        ModelTier tier,
        Effort effort,
        String featureContext,
        @Singular("part") List<ContentPart> content,
        Integer maxTokens,
        String relatedEntityType,
        UUID relatedEntityId) {}
