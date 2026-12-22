package ua.uateacher.service.mapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.contract.model.CompetencyMasteryResponse;
import ua.uateacher.contract.model.EvidenceResponse;
import ua.uateacher.contract.model.KnowledgeMapCell;
import ua.uateacher.contract.model.KnowledgeMapResponse;
import ua.uateacher.contract.model.MasteryHistoryEntry;
import ua.uateacher.contract.model.MasteryReason;
import ua.uateacher.persistence.jpa.entity.Competency;
import ua.uateacher.persistence.jpa.entity.CompetencyEvidence;
import ua.uateacher.persistence.jpa.entity.StudentCompetency;
import ua.uateacher.persistence.jpa.entity.StudentCompetencyHistory;

/** Knowledge map and mastery detail; the student sees the same shapes as the parent. */
@Mapper
public interface KnowledgeMapper {

    KnowledgeMapCell cell(ua.uateacher.persistence.jpa.entity.KnowledgeMapCell cell);

    @Mapping(target = "evidenceId", source = "id")
    EvidenceResponse evidence(CompetencyEvidence e);

    MasteryHistoryEntry history(StudentCompetencyHistory h);

    default KnowledgeMapResponse map(
            String algorithmVersion, List<ua.uateacher.persistence.jpa.entity.KnowledgeMapCell> cells) {
        return new KnowledgeMapResponse(
                algorithmVersion, cells.stream().map(this::cell).toList());
    }

    /** The fields of a mastery detail, assembled by the service; MapStruct maps them by name. */
    record MasteryView(
            UUID competencyId,
            String code,
            String statement,
            MasteryLevel level,
            boolean decaying,
            BigDecimal masteryScore,
            BigDecimal confidence,
            BigDecimal retention,
            BigDecimal halfLifeDays,
            int successCount,
            int distinctSuccessDays,
            int distinctExerciseTypes,
            Instant lastEvidenceAt,
            Instant nextReviewDue,
            String algorithmVersion,
            List<MasteryReason> reasons,
            List<CompetencyEvidence> evidence,
            List<StudentCompetencyHistory> history) {}

    CompetencyMasteryResponse mastery(MasteryView view);

    /** A competency with its projection, or NOT_ASSESSED when the student has none yet. */
    default CompetencyMasteryResponse mastery(
            Competency c,
            StudentCompetency s,
            List<CompetencyEvidence> evidence,
            List<StudentCompetencyHistory> history) {
        if (Objects.isNull(s))
            return mastery(new MasteryView(
                    c.getId(),
                    c.getCode(),
                    c.getStatement(),
                    MasteryLevel.NOT_ASSESSED,
                    false,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    0,
                    null,
                    null,
                    null,
                    List.of(),
                    evidence,
                    history));
        return mastery(new MasteryView(
                c.getId(),
                c.getCode(),
                c.getStatement(),
                s.getLevel(),
                s.isDecaying(),
                s.getMasteryScore(),
                s.getConfidence(),
                s.getRetention(),
                s.getHalfLifeDays(),
                s.getSuccessCount(),
                s.getDistinctSuccessDays(),
                s.getDistinctExerciseTypes(),
                s.getLastEvidenceAt(),
                s.getNextReviewDue(),
                s.getAlgorithmVersion(),
                reasons(s.getReasons()),
                evidence,
                history));
    }

    default List<MasteryReason> reasons(JsonNode json) {
        if (Objects.isNull(json) || !json.isArray()) return List.of();
        return StreamSupport.stream(json.spliterator(), false)
                .map(r -> new MasteryReason(
                        MasteryReason.CodeEnum.fromValue(r.get("code").asString()),
                        r.get("current").decimalValue(),
                        r.get("needed").decimalValue()))
                .toList();
    }

    // the student API has its own generated copies of the same schemas
    ua.uateacher.contract.student.model.KnowledgeMapResponse toStudent(KnowledgeMapResponse map);

    ua.uateacher.contract.student.model.CompetencyMasteryResponse toStudent(CompetencyMasteryResponse mastery);
}
