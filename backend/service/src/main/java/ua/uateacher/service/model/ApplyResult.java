package ua.uateacher.service.model;

import java.util.UUID;

/** What applying a version's accepted proposals produced. */
public record ApplyResult(UUID curriculumVersionId, int materialsCreated) {
    public static final ApplyResult NOTHING = new ApplyResult(null, 0);
}
