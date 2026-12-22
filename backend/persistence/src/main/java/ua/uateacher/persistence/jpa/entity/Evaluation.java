package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.EvaluationKind;
import ua.uateacher.common.domain.EvaluationOutcome;
import ua.uateacher.common.domain.EvaluationStatus;
import ua.uateacher.common.domain.NextAction;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** One evaluation of a task attempt or a diagnostic item (ARCH-01 §6.1); superseded, never edited once COMPLETED (D-04). */
@Entity
@Table(schema = "assessment", name = "evaluation")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Evaluation {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;
    private String subjectKind;
    private UUID taskAttemptId;
    private UUID diagnosticItemId;

    @Enumerated(EnumType.STRING)
    private EvaluationKind kind;

    @Enumerated(EnumType.STRING)
    private EvaluationStatus status;

    private UUID rubricVersionId;
    private UUID gradeScaleVersionId;
    private BigDecimal totalScore;
    private Integer grade12;

    @Enumerated(EnumType.STRING)
    private EvaluationOutcome outcome;

    private BigDecimal confidence;
    private int sampleCount;
    private BigDecimal sampleSpread;
    private boolean rechecked;
    private String explanationUk;

    @Enumerated(EnumType.STRING)
    private NextAction recommendedNextAction;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode evidence;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode itemResults;

    private Boolean demonstratesUnderstanding;
    private String failureCode;
    private String promptVersion;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "model_invocation_ids")
    private UUID[] modelInvocationIds;

    private String rawAnalysisRef;
    private UUID supersedesId;
    private Instant startedAt;
    private Instant completedAt;

    @Version
    private Integer version;
}
