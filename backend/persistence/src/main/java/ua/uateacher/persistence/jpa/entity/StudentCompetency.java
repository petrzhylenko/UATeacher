package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** The mastery projection of one competency for one student; written only by the mastery calculator (K2). */
@Entity
@Table(schema = "knowledge", name = "student_competency")
@IdClass(StudentCompetency.Key.class)
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class StudentCompetency {
    @Id
    private UUID studentId;

    @Id
    @Column(name = "competency_id")
    private UUID competencyId;

    private UUID householdId;

    @Enumerated(EnumType.STRING)
    private MasteryLevel level;

    private boolean decaying;
    private BigDecimal masteryScore;
    private BigDecimal confidence;
    private BigDecimal retention;
    private BigDecimal halfLifeDays;
    private int successCount;
    private int distinctSuccessDays;
    private int distinctExerciseTypes;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode reasons;

    private Instant lastEvidenceAt;
    private Instant lastAssessedAt;
    private Instant nextReviewDue;
    private String algorithmVersion;
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "competency_id", insertable = false, updatable = false)
    private Competency competency;

    @Getter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID studentId;
        private UUID competencyId;
    }
}
