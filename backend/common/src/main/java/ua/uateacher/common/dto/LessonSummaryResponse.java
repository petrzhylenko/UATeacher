package ua.uateacher.common.dto;

/** Lesson list entry. */
public record LessonSummaryResponse(
        MaterialResponse lesson,
        int childCount) {}
