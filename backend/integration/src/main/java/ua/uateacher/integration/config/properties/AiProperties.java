package ua.uateacher.integration.config.properties;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import ua.uateacher.integration.llm.ModelTier;

@ConfigurationProperties("uat.ai")
public record AiProperties(String provider, Claude claude, ClaudeCli claudeCli) {
    /** {@code uat.ai.claude-cli}: the local Claude Code CLI, development only (D-113); models come from {@code claude}. */
    public record ClaudeCli(String command, Duration timeout) {}

    public record Claude(Map<ModelTier, String> models, Boolean fallbacks, Duration timeout) {
        public String model(ModelTier tier) {
            String m = Objects.isNull(models) ? null : models.get(tier);
            if (Objects.isNull(m) && Objects.nonNull(models)) m = models.get(ModelTier.PRIMARY);
            if (Objects.isNull(m)) throw new IllegalStateException("No model configured for tier " + tier);
            return m;
        }
    }
}
