package ua.uateacher.service.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a generation prompt may receive (ARCH-09 §6.1, D-09): subject, grade, difficulty, the lesson's validated
 * materials and the enrolled competencies they teach. Nothing personal.
 *
 * @param competencyRefs prompt ref ("C1") → competency
 */
public record TaskContextPack(
        UUID subjectId,
        String subjectCode,
        String subjectName,
        int grade,
        int difficulty,
        Material lesson,
        List<Material> children,
        Map<String, CompetencyView> competencyRefs) {
    public record Material(UUID id, String kind, String label, String title, String text) {}

    public List<UUID> materialIds() {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(lesson), children.stream())
                .map(Material::id)
                .toList();
    }
}
