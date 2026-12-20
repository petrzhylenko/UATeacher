package ua.uateacher.common.dto;

import java.util.UUID;

/** "competencyId requires prerequisiteId". */
public record CompetencyDependencyResponse(
        UUID id,
        UUID competencyId,
        UUID prerequisiteId,
        String strength,
        String origin) {}
