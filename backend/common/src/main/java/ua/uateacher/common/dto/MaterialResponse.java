package ua.uateacher.common.dto;

import java.util.UUID;

/** A learning material: a lesson or one of its parts (theory, exercise, reading text). */
public record MaterialResponse(
        UUID id,
        UUID documentVersionId,
        UUID subjectId,
        Integer grade,
        UUID parentMaterialId,
        String kind,
        String title,
        String label,
        int ordinal,
        int firstPage,
        int lastPage,
        String summary,
        String status) {}
