package ua.uateacher.common.dto;

import java.util.List;
import java.util.UUID;

/** A curriculum with its versions. */
public record CurriculumResponse(
        UUID id,
        String name,
        String kind,
        String authors,
        String issuer,
        boolean shared,
        List<CurriculumVersionSummaryResponse> versions) {}
