package ua.uateacher.common.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** Adds a subject with a grade range to a DRAFT version. */
public record AddCurriculumSubjectRequest(
        @NotBlank String subjectCode,
        @Min(1) @Max(12) int gradeFrom,
        @Min(1) @Max(12) int gradeTo) {}
