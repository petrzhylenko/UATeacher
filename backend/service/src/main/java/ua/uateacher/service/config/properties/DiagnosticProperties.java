package ua.uateacher.service.config.properties;

import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code uat.diagnostic} (S-07.6): items per session (12 by default, about a quarter of an hour for a primary-school
 * student) and whether a started enrollment opens its diagnostic by itself (D-73).
 */
@ConfigurationProperties("uat.diagnostic")
public record DiagnosticProperties(Integer itemBudget, Boolean autoStart) {
    public int budget() {
        return Objects.requireNonNullElse(itemBudget, 12);
    }

    public boolean autoStartOn() {
        return Objects.isNull(autoStart) || autoStart;
    }
}
