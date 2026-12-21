package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.MaterialsApi;
import ua.uateacher.contract.model.LessonSummaryResponse;
import ua.uateacher.contract.model.MaterialDetailResponse;
import ua.uateacher.service.MaterialService;

/** Learning materials created from approved textbook proposals. */
@RestController
@RequiredArgsConstructor
public class MaterialController implements MaterialsApi {
    private final MaterialService materials;

    @Override
    public List<LessonSummaryResponse> listLessons(String subjectCode, Integer grade, UUID document) {
        return materials.lessons(subjectCode, grade, document);
    }

    @Override
    public MaterialDetailResponse getMaterial(UUID id) {
        return materials.material(id);
    }
}
