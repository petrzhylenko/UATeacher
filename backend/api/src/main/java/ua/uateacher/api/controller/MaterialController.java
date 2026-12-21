package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.dto.LessonSummaryResponse;
import ua.uateacher.common.dto.MaterialDetailResponse;
import ua.uateacher.service.MaterialService;

/** Learning materials created from approved textbook proposals. */
@RestController
@RequestMapping("/api/parent")
@RequiredArgsConstructor
public class MaterialController {
    private final MaterialService materials;

    @GetMapping("/materials")
    public List<LessonSummaryResponse> lessons(
            @RequestParam(required = false) String subjectCode,
            @RequestParam(required = false) Integer grade,
            @RequestParam(required = false) UUID document) {
        return materials.lessons(subjectCode, grade, document);
    }

    @GetMapping("/materials/{id}")
    public MaterialDetailResponse material(@PathVariable UUID id) {
        return materials.material(id);
    }
}
