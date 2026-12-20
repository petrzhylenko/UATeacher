package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** Adds a prerequisite. */
public record AddDependencyRequest(
        @NotNull UUID prerequisiteId,
        @NotNull @Pattern(regexp = "REQUIRED|RECOMMENDED") String strength) {}
