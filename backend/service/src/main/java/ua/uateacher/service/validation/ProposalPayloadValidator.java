package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;
import static ua.uateacher.common.exception.ExceptionUtils.throwIfViolations;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.MaterialKind;
import ua.uateacher.common.domain.ProposalType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.model.DocumentVersionView;

/** Checks a parent's edit of a proposal payload before it is stored (S-04.5). */
@Component
@RequiredArgsConstructor
public class ProposalPayloadValidator {
    private final CompetencyQueryService competencies;

    public void validate(ProposalType type, JsonNode payload, DocumentVersionView v) {
        throwIfInvalid(Objects.isNull(payload) || !payload.isObject(), "payload", "REQUIRED");
        List<FieldViolation> errors = switch (type) {
            case COMPETENCY -> competency(payload, v);
            case LEARNING_MATERIAL -> material(payload, v);
            // a prerequisite link is approved or rejected as proposed (D-118)
            case COMPETENCY_DEPENDENCY -> List.of(new FieldViolation("payload", "NOT_EDITABLE"));
        };
        throwIfViolations(errors, ErrorCode.VALIDATION_FAILED);
    }

    private List<FieldViolation> competency(JsonNode pl, DocumentVersionView v) {
        List<FieldViolation> errors = new ArrayList<>();
        if (pl.path("statement").asString("").isBlank()) errors.add(new FieldViolation("statement", "REQUIRED"));
        if (!pl.path("nodePath").isArray()) errors.add(new FieldViolation("nodePath", "REQUIRED"));
        int grade = pl.path("grade").asInt(0);
        int max = Objects.isNull(v.document().getGradeTo()) ? 12 : v.gradeTo();
        if (grade < v.gradeFrom() || grade > max)
            errors.add(new FieldViolation("grade", "RANGE", Map.of("min", v.gradeFrom(), "max", max)));
        return errors;
    }

    private List<FieldViolation> material(JsonNode pl, DocumentVersionView v) {
        List<FieldViolation> errors = new ArrayList<>();
        Integer pageCount = v.version().getPageCount();
        int pages = Objects.requireNonNullElse(pageCount, Integer.MAX_VALUE);
        if (pl.path("title").asString("").isBlank()) errors.add(new FieldViolation("title", "REQUIRED"));
        int first = pl.path("firstPage").asInt(0);
        int last = pl.path("lastPage").asInt(0);
        if (first < 1 || last < first || last > pages) errors.add(new FieldViolation("firstPage", "RANGE"));
        int i = 0;
        for (JsonNode m : pl.path("materials")) {
            if (!MaterialKind.isPart(m.path("kind").asString("")))
                errors.add(new FieldViolation("materials[" + i + "].kind", "UNKNOWN"));
            int page = m.path("page").asInt(0);
            if (page < first || page > last) errors.add(new FieldViolation("materials[" + i + "].page", "RANGE"));
            i++;
        }
        Set<UUID> ids = new HashSet<>();
        try {
            pl.path("competencyIds").forEach(c -> ids.add(UUID.fromString(c.asString())));
        } catch (IllegalArgumentException e) {
            errors.add(new FieldViolation("competencyIds", "INVALID"));
        }
        if (!ids.isEmpty() && competencies.byIds(ids).size() != ids.size())
            errors.add(new FieldViolation("competencyIds", "UNKNOWN"));
        return errors;
    }
}
