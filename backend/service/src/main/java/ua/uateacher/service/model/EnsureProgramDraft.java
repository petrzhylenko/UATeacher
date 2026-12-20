package ua.uateacher.service.model;

import java.util.UUID;

/** Prepare (or reuse) the DRAFT curriculum version a PROGRAM document's proposals are applied to (D-90). */
public record EnsureProgramDraft(
        UUID documentVersionId, String title, UUID subjectId, int gradeFrom, int gradeTo) {}
