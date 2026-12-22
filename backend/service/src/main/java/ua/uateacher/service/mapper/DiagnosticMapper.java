package ua.uateacher.service.mapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.mapstruct.Mapper;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.DiagnosticSelector;
import ua.uateacher.contract.model.DiagnosticCompetencyResult;
import ua.uateacher.contract.model.DiagnosticSessionResponse;
import ua.uateacher.contract.model.DiagnosticVerdict;
import ua.uateacher.contract.student.model.DiagnosticTopic;
import ua.uateacher.contract.student.model.StudentDiagnosticSession;
import ua.uateacher.contract.student.model.StudentTaskItem;
import ua.uateacher.persistence.jpa.entity.DiagnosticItem;
import ua.uateacher.persistence.jpa.entity.DiagnosticSession;

/** Diagnostic sessions for the parent (results per competency) and the student (the current step, never a key). */
@Mapper
public interface DiagnosticMapper {
    default DiagnosticSessionResponse forParent(DiagnosticSession s, String subjectName, List<DiagnosticItem> items) {
        Map<UUID, List<DiagnosticItem>> byCompetency = new LinkedHashMap<>();
        items.stream()
                .filter(i -> Objects.nonNull(i.getAnsweredAt()))
                .forEach(i -> byCompetency
                        .computeIfAbsent(i.getCompetencyId(), k -> new ArrayList<>())
                        .add(i));
        List<DiagnosticCompetencyResult> competencies = byCompetency.values().stream()
                .map(list -> {
                    List<Boolean> results =
                            list.stream().map(DiagnosticItem::getPassed).toList();
                    var c = list.getFirst().getCompetency();
                    return new DiagnosticCompetencyResult(
                            c.getId(),
                            c.getCode(),
                            c.getStatement(),
                            results,
                            DiagnosticVerdict.valueOf(
                                    DiagnosticSelector.verdict(results).name()));
                })
                .toList();
        long answered =
                items.stream().filter(i -> Objects.nonNull(i.getAnsweredAt())).count();
        long passed =
                items.stream().filter(i -> Boolean.TRUE.equals(i.getPassed())).count();
        return new DiagnosticSessionResponse(
                s.getId(),
                s.getEnrollmentId(),
                subjectName,
                s.getStatus(),
                s.getItemBudget(),
                (int) answered,
                (int) passed,
                s.getStartedAt(),
                s.getCompletedAt(),
                Objects.nonNull(s.getGeneratingSince()),
                s.getFailureCode(),
                competencies);
    }

    default StudentDiagnosticSession forStudent(
            DiagnosticSession s, String subjectName, List<DiagnosticItem> items, List<DiagnosticTopic> topics) {
        DiagnosticItem open = items.stream()
                .filter(i -> Objects.isNull(i.getAnsweredAt()))
                .findFirst()
                .orElse(null);
        int answered = (int)
                items.stream().filter(i -> Objects.nonNull(i.getAnsweredAt())).count();
        return new StudentDiagnosticSession(
                s.getId(),
                subjectName,
                s.getStatus(),
                s.getItemBudget(),
                answered,
                Objects.isNull(s.getSelfReportedAt()),
                topics,
                Objects.isNull(open) ? null : item(open),
                Objects.nonNull(s.getGeneratingSince()),
                s.getGeneratingSince(),
                Objects.nonNull(s.getFailureCode()));
    }

    /** What the student sees of a question: the prompt only. */
    default StudentTaskItem item(DiagnosticItem i) {
        JsonNode p = i.getPrompt();
        List<String> options = new ArrayList<>();
        p.path("options").forEach(o -> options.add(o.asString()));
        return new StudentTaskItem(
                i.getId(),
                i.getOrdinal(),
                i.getItemType().name(),
                p.path("text").asString(""),
                options,
                p.has("blanks") ? p.get("blanks").asInt() : null,
                i.getPoints());
    }
}
