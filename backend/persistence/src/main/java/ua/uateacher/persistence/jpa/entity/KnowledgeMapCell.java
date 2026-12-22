package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import ua.uateacher.common.domain.MasteryLevel;

/** A row of the {@code knowledge.v_knowledge_map} view (ARCH-02 §8): an enrolled competency with its level. */
@Entity
@Immutable
@Table(schema = "knowledge", name = "v_knowledge_map")
@IdClass(KnowledgeMapCell.Key.class)
@Getter
@NoArgsConstructor
public class KnowledgeMapCell {
    @Id
    private UUID enrollmentId;

    @Id
    private UUID competencyId;

    private UUID householdId;
    private UUID studentId;
    private UUID subjectId;
    private String subjectName;
    private String code;
    private String statement;
    private int grade;
    private UUID nodeId;
    private String nodeTitle;
    private String nodePath;

    @Enumerated(EnumType.STRING)
    private MasteryLevel level;

    private boolean decaying;
    private BigDecimal masteryScore;
    private BigDecimal confidence;
    private Instant lastEvidenceAt;

    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID enrollmentId;
        private UUID competencyId;
    }
}
