package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotNull;

/** Activates a DRAFT version seen at this version. */
public record ActivateRequest(
        @NotNull Integer version) {}
