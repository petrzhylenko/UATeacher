package ua.uateacher.service;

import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.service.model.TaskContextPack;

/** Builds the generation context pack for a lesson (ARCH-09 §6, D-09). Call inside a transaction. */
public interface TaskContextBuilder {
    TaskContextPack build(Enrollment enrollment, LearningMaterial lesson, int difficulty);
}
