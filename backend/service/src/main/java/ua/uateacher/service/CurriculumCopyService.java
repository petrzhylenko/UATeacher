package ua.uateacher.service;

import java.util.UUID;

/** Copies the content of one curriculum version into another, empty DRAFT version (D-98). */
public interface CurriculumCopyService {
    /** @return number of competencies copied */
    int copyContent(UUID sourceVersionId, UUID targetVersionId);
}
