package ua.uateacher.service.model;

import java.util.List;
import java.util.UUID;

/** A competency with its subject code and node path, as extraction and materials need it. */
public record CompetencyView(
        UUID id,
        String code,
        String statement,
        int grade,
        UUID curriculumSubjectId,
        String subjectCode,
        List<String> nodePath,
        String status) {}
