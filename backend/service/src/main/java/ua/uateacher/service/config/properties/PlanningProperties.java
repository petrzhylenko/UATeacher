package ua.uateacher.service.config.properties;

import java.time.LocalTime;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code uat.planning}: the planner's horizon and, until device policy exists (E-16), the default limits read
 * through {@code DeviceLimitsPort} (T-15.2.2). The learning block defaults to 45 minutes with a 15-minute break (a
 * school lesson); the device's 180-minute screen limit is a separate, later policy.
 */
@ConfigurationProperties("uat.planning")
public record PlanningProperties(
        Integer horizonDays,
        LocalTime windowStart,
        LocalTime windowEnd,
        Integer maxContinuousMinutes,
        Integer breakMinutes,
        Integer maxSupplyPerRun,
        Integer openTaskTarget,
        Boolean triggers,
        Boolean supply) {
    public int horizon() {
        return Objects.requireNonNullElse(horizonDays, 7);
    }

    public LocalTime start() {
        return Objects.requireNonNullElse(windowStart, LocalTime.of(8, 0));
    }

    public LocalTime end() {
        return Objects.requireNonNullElse(windowEnd, LocalTime.of(21, 0));
    }

    public int continuous() {
        return Objects.requireNonNullElse(maxContinuousMinutes, 45);
    }

    public int pause() {
        return Objects.requireNonNullElse(breakMinutes, 15);
    }

    public int supplyLimit() {
        return Objects.requireNonNullElse(maxSupplyPerRun, 2);
    }

    /** Open tasks (with those being generated) an enrollment should have; below it new material is requested. */
    public int openTarget() {
        return Objects.requireNonNullElse(openTaskTarget, 2);
    }

    public boolean triggersOn() {
        return Objects.isNull(triggers) || triggers;
    }

    public boolean supplyOn() {
        return Objects.isNull(supply) || supply;
    }
}
