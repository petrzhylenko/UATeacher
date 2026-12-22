package ua.uateacher.service.impl;

import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.service.DeviceLimitsPort;
import ua.uateacher.service.config.properties.PlanningProperties;

/** Default device limits from {@code uat.planning} until device policy exists (T-15.2.2). */
@Component
@RequiredArgsConstructor
public class DefaultDeviceLimits implements DeviceLimitsPort {
    private final PlanningProperties props;

    @Override
    public DayLimits limits(UUID studentId, LocalDate day) {
        return new DayLimits(props.start(), props.end(), props.continuous(), props.pause());
    }
}
