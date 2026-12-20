package ua.uateacher.common.dto;

import java.util.List;

/** A lesson with its parts and linked competencies. */
public record MaterialDetailResponse(
        MaterialResponse material,
        String textContent,
        List<MaterialWithTextResponse> children,
        List<CompetencyRefResponse> competencies) {}
