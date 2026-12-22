package ua.uateacher.service.model;

import java.util.UUID;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskType;

/** A validated request to generate one task for a lesson (P8 {@code requestTasks}, first cut). */
public record TaskGenerationCommand(
        UUID studentId, UUID enrollmentId, UUID lessonMaterialId, TaskType taskType, int difficulty, TaskMode mode) {}
