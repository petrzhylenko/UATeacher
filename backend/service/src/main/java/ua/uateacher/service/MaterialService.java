package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.common.dto.LessonSummaryResponse;
import ua.uateacher.common.dto.MaterialDetailResponse;

/** Read side of learning materials: lessons with their theory, exercises and reading texts. */
public interface MaterialService {
    List<LessonSummaryResponse> lessons(String subjectCode, Integer grade, UUID documentVersionId);

    MaterialDetailResponse material(UUID id);
}
