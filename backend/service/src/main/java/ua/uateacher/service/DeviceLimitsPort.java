package ua.uateacher.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * The device's hard limits for a day (ARCH-01 §9 P1): allowed window, max continuous activity, break length. Device
 * policy (E-16) will implement it from the signed policy; until then a default from configuration does.
 */
public interface DeviceLimitsPort {
    record DayLimits(LocalTime windowStart, LocalTime windowEnd, int maxContinuousMinutes, int breakMinutes) {}

    DayLimits limits(UUID studentId, LocalDate day);
}
