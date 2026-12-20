package ua.uateacher.common.dto;

import jakarta.validation.constraints.Size;

/** Renames or reorders a node. */
public record UpdateCurriculumNodeRequest(
        @Size(min = 1, max = 500) String title,
        Integer ordinal) {}
