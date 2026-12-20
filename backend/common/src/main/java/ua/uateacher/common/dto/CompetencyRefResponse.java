package ua.uateacher.common.dto;

import java.util.List;
import java.util.UUID;

/** A competency a material is linked to. */
public record CompetencyRefResponse(
        UUID id,
        String code,
        String statement,
        int grade,
        String subjectCode,
        List<String> nodePath) {}
