package ua.uateacher.persistence.jpa.entity;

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
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import ua.uateacher.common.domain.ScoringMode;

@Entity
@Immutable
@Table(schema = "assessment", name = "evaluation_criterion_score")
@IdClass(EvaluationCriterionScore.Key.class)
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationCriterionScore {
    @Id
    private UUID evaluationId;

    @Id
    @jakarta.persistence.Column(name = "criterion_id")
    private UUID criterionId;

    private BigDecimal points;
    private BigDecimal maxPoints;

    @Enumerated(EnumType.STRING)
    private ScoringMode source;

    private String justificationUk;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "criterion_id", referencedColumnName = "id", insertable = false, updatable = false)
    private RubricCriterion criterion;

    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID evaluationId;
        private UUID criterionId;
    }
}
