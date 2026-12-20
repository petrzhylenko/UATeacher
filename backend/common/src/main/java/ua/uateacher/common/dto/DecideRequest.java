package ua.uateacher.common.dto;

import jakarta.validation.constraints.NotNull;

/** Approve or reject with the version the parent saw (optimistic concurrency). */
public record DecideRequest(
        @NotNull Integer version) {}
