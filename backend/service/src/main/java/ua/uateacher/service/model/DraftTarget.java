package ua.uateacher.service.model;

import java.util.UUID;

public record DraftTarget(UUID curriculumId, UUID curriculumVersionId, UUID curriculumSubjectId) {}
