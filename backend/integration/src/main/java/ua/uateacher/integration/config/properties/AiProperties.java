package ua.uateacher.integration.config.properties;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import ua.uateacher.integration.llm.ModelTier;

@ConfigurationProperties("uat.ai")
public record AiProperties(String provider, Claude claude) {
    public record Claude(Map<ModelTier, String> models, Boolean fallbacks, Duration timeout) {
        public String model(ModelTier tier) {
            String m = models == null ? null : models.get(tier);
            if (m == null && models != null) m = models.get(ModelTier.PRIMARY);
            if (m == null) throw new IllegalStateException("No model configured for tier " + tier);
            return m;
        }
    }
}
