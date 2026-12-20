package ua.uateacher.common.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Adds a competency by hand (source page and quote stay required, CT1). */
public record AddCompetencyRequest(
        @Size(max = 100) String code,
        @NotBlank @Size(max = 4000) String statement,
        @Min(1) @Max(12) int grade,
        @NotNull UUID sourceDocumentVersionId,
        @Min(1) int sourcePage,
        @NotBlank @Size(max = 4000) String sourceQuote) {}
