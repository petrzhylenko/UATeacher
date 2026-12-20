package ua.uateacher.common.dto;

import java.util.UUID;

/** Result of completing a review: what was applied and where. */
public record ReviewCompletedResponse(
        UUID documentVersionId,
        int applied,
        UUID curriculumVersionId,
        int materialsCreated) {}
