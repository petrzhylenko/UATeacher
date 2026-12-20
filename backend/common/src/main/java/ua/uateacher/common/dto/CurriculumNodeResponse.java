package ua.uateacher.common.dto;

import java.util.List;
import java.util.UUID;

/** Section, topic or subtopic with its children and competencies. */
public record CurriculumNodeResponse(
        UUID id,
        UUID parentId,
        String nodeType,
        String title,
        int ordinal,
        List<CurriculumNodeResponse> children,
        List<CompetencyResponse> competencies) {}
