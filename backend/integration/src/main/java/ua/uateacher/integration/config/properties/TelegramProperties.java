package ua.uateacher.integration.config.properties;

import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code uat.telegram}: {@code mode} {@code off} (default: no bot), {@code bot} (the Bot API with {@code token}, from
 * the environment only) or {@code fake} (tests, offline development).
 */
@ConfigurationProperties("uat.telegram")
public record TelegramProperties(
        String mode, String token, String botUsername, String apiUrl, Integer pollTimeoutSeconds) {
    public String apiUrlOrDefault() {
        return Objects.requireNonNullElse(apiUrl, "https://api.telegram.org");
    }

    public int pollTimeout() {
        return Objects.requireNonNullElse(pollTimeoutSeconds, 50);
    }
}
