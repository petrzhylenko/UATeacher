package ua.uateacher.common.dto;

import java.util.List;
import java.util.UUID;

/** One subject of a version with its node tree. */
public record CurriculumSubjectTreeResponse(
        UUID id,
        UUID subjectId,
        String subjectCode,
        String subjectName,
        int gradeFrom,
        int gradeTo,
        List<CurriculumNodeResponse> nodes) {}
