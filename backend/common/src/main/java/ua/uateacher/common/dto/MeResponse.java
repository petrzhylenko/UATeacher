package ua.uateacher.common.dto;

import java.util.List;
import java.util.UUID;

/** The signed-in parent (ARCH-06 §4.2). */
public record MeResponse(
        UUID parentId,
        String displayName,
        List<String> roles,
        UUID householdId,
        String timezone,
        boolean onboardingComplete) {}
