package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.exception;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.MaterialKind;
import ua.uateacher.common.domain.MaterialSlicer;
import ua.uateacher.common.domain.MaterialStatus;
import ua.uateacher.common.domain.Pages;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.ParsedDocumentService;
import ua.uateacher.service.model.ApplyResult;
import ua.uateacher.service.model.DocumentVersionView;

/**
 * TEXTBOOK documents: each accepted lesson becomes a LESSON material with the page range's text, and its parts
 * (theory, exercises, reading texts) become child materials sliced from that text.
 */
@Component
@Slf4j
class TextbookProposalApplier extends AbstractProposalApplier {
    private final LearningMaterialRepository materials;
    private final ParsedDocumentService parsed;
    private final CompetencyQueryService competencies;

    TextbookProposalApplier(
            ProposalRepository proposals,
            LearningMaterialRepository materials,
            ParsedDocumentService parsed,
            CompetencyQueryService competencies) {
        super(proposals);
        this.materials = materials;
        this.parsed = parsed;
        this.competencies = competencies;
    }

    @Override
    public ExtractionKind kind() {
        return ExtractionKind.TEXTBOOK;
    }

    @Override
    public ApplyResult apply(DocumentVersionView v, List<Proposal> accepted) {
        Pages pages = new Pages(
                parsed.load(v.householdId(), v.id()).orElseThrow(() -> exception(ErrorCode.NOT_PARSED, v.id())));
        Map<UUID, Competency> linkable = linkableCompetencies(accepted);
        int ordinal = materials.nextLessonOrdinal(v.id());
        int created = 0;
        for (Proposal p : accepted) {
            created += lesson(v, p, pages, linkable, ordinal++);
        }
        log.info("{} lessons applied from version {}: {} materials in total", accepted.size(), v.id(), created);
        return new ApplyResult(null, created);
    }

    /** Creates the lesson and its parts; returns how many materials were created. */
    private int lesson(DocumentVersionView v, Proposal p, Pages pages, Map<UUID, Competency> linkable, int ordinal) {
        JsonNode pl = p.effectivePayload();
        int first = pl.path("firstPage").asInt(p.getSourcePage());
        int last = Math.max(first, pl.path("lastPage").asInt(first));
        Integer grade =
                pl.path("grade").isInt() ? Integer.valueOf(pl.path("grade").asInt()) : v.singleGrade();
        Pages.Range range = pages.range(first, last);
        Set<Competency> links = new HashSet<>();
        pl.path("competencyIds").forEach(c -> {
            Competency competency = linkable.get(UUID.fromString(c.asString()));
            if (Objects.nonNull(competency)) links.add(competency);
        });
        LearningMaterial lesson = materials.insert(material(v, p, grade)
                .kind(MaterialKind.LESSON)
                .title(pl.path("title").asString())
                .label(blankToNull(pl.path("label").asString("")))
                .ordinal(ordinal)
                .firstPage(first)
                .lastPage(last)
                .textContent(range.text())
                .competencies(links)
                .build());
        List<JsonNode> parts = new ArrayList<>();
        pl.path("materials").forEach(parts::add);
        var pieces = MaterialSlicer.slice(
                range,
                parts.stream().map(m -> m.path("page").asInt(first)).toList(),
                parts.stream().map(m -> m.path("quote").asString("")).toList());
        for (int i = 0; i < parts.size(); i++) {
            JsonNode m = parts.get(i);
            int page = Math.clamp(m.path("page").asInt(first), first, last);
            String kind = m.path("kind").asString("THEORY");
            String label = blankToNull(m.path("label").asString(""));
            String summary = m.path("summaryUk").asString("");
            materials.insert(material(v, p, grade)
                    .parentMaterialId(lesson.getId())
                    .kind(MaterialKind.isPart(kind) ? MaterialKind.valueOf(kind) : MaterialKind.THEORY)
                    .title(materialTitle(kind, label, summary))
                    .label(label)
                    .ordinal(i + 1)
                    .firstPage(page)
                    .lastPage(page)
                    .textContent(pieces.get(i).text())
                    .summary(blankToNull(summary))
                    .build());
        }
        markApplied(p, lesson.getId());
        log.debug(
                "Lesson {} '{}' (pages {}-{}) with {} parts and {} competencies",
                lesson.getId(),
                lesson.getTitle(),
                first,
                last,
                parts.size(),
                links.size());
        return 1 + parts.size();
    }

    /** The competencies referenced by the proposals that the household may link. */
    private Map<UUID, Competency> linkableCompetencies(List<Proposal> accepted) {
        Set<UUID> wanted = new HashSet<>();
        for (Proposal p : accepted)
            p.effectivePayload().path("competencyIds").forEach(c -> wanted.add(UUID.fromString(c.asString())));
        return competencies.visibleEntities(wanted).stream()
                .collect(Collectors.toMap(Competency::getId, Function.identity()));
    }

    private static LearningMaterial.LearningMaterialBuilder material(DocumentVersionView v, Proposal p, Integer grade) {
        return LearningMaterial.builder()
                .id(Ids.next())
                .householdId(v.householdId())
                .documentVersionId(v.id())
                .subjectId(v.subjectId())
                .grade(grade)
                .status(MaterialStatus.ACTIVE)
                .createdFromProposalId(p.getId());
    }

    static String materialTitle(String kind, String label, String summary) {
        String base = switch (kind) {
            case "EXERCISE" -> Objects.isNull(label) ? "Вправа" : "Вправа " + label;
            case "READING_TEXT" -> "Текст для читання";
            default -> "Правило";
        };
        if (summary.isBlank() || "EXERCISE".equals(kind)) return base;
        String s = summary.strip();
        return base + ": " + (s.length() > 80 ? s.substring(0, 77) + "…" : s);
    }

    private static String blankToNull(String s) {
        return Objects.isNull(s) || s.isBlank() ? null : s.strip();
    }
}
