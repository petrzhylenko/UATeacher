package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Adds a section, topic or subtopic. */
public record AddCurriculumNodeRequest(
        @NotNull UUID curriculumSubjectId,
        UUID parentId,
        @NotNull @Pattern(regexp = "SECTION|TOPIC|SUBTOPIC") String nodeType,
        @NotBlank @Size(max = 500) String title) {}
