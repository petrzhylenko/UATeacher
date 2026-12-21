package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** New household curriculum. */
public record CreateCurriculumRequest(
        @NotBlank @Size(max = 300) String name,

        @NotNull @Pattern(regexp = "STANDARD_PROGRAM|MODEL_PROGRAM|SUBJECT_PROGRAM")
        String kind,

        @Size(max = 300) String authors,
        @Size(max = 300) String issuer) {}
