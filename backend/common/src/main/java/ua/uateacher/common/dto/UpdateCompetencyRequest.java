package ua.uateacher.common.dto;

import jakarta.validation.constraints.Size;

/** Partial competency update. */
public record UpdateCompetencyRequest(
        @Size(min = 1, max = 100) String code,
        @Size(min = 1, max = 4000) String statement,
        Integer grade) {}
