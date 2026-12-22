package ua.uateacher.service.config.properties;

import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code uat.reports}: the local hour of the daily report (default 20) and whether the AI narrative is asked for. */
@ConfigurationProperties("uat.reports")
public record ReportProperties(Integer dailyHour, Boolean narrative) {
    public int hour() {
        return Objects.requireNonNullElse(dailyHour, 20);
    }

    public boolean narrativeOn() {
        return Objects.isNull(narrative) || narrative;
    }
}
