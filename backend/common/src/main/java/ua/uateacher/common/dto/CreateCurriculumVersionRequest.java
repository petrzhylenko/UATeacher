package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** New DRAFT edition of a curriculum. */
public record CreateCurriculumVersionRequest(
        @NotBlank @Size(max = 200) String editionLabel) {}
