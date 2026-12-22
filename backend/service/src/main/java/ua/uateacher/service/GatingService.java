package ua.uateacher.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.contract.model.GatingCheckResponse;
import ua.uateacher.contract.model.GatingOverrideRequest;
import ua.uateacher.contract.model.GatingOverrideResponse;

/**
 * Prerequisite gating (ARCH-01 §5.3, S-06.5): work on a competency may start when each REQUIRED prerequisite is
 * PROFICIENT or MASTERED (DECAYING still counts), or the parent granted an override for that competency. Overrides
 * change access only, never mastery.
 */
public interface GatingService {

    record Unmet(UUID competencyId, UUID prerequisiteId, MasteryLevel level) {}

    record Check(boolean canStart, List<Unmet> unmet) {}

    Check check(UUID studentId, Collection<UUID> competencyIds);

    /** The student's level of a competency, counting its EQUIVALENT lineage (progress carries over editions). */
    MasteryLevel level(UUID studentId, UUID competencyId);

    /** Whether the level meets gating and remediation (PROFICIENT or MASTERED). */
    static boolean met(MasteryLevel level) {
        return level == MasteryLevel.PROFICIENT || level == MasteryLevel.MASTERED;
    }

    /** Publishes {@code knowledge.gap.detected} for each unmet prerequisite of a task that gating stopped. */
    void reportGaps(UUID studentId, List<Unmet> unmet);

    GatingCheckResponse taskGating(UUID taskId);

    List<GatingOverrideResponse> overrides(UUID studentId);

    GatingOverrideResponse create(UUID studentId, GatingOverrideRequest request);

    GatingOverrideResponse revoke(UUID overrideId);
}
