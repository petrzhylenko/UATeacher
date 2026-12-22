package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** One question or exercise of a task (ARCH-01 §7.1). The answer key never reaches the student API. */
@Entity
@Immutable // Items never change once stored: content is frozen (W6) and a new exam variant is new rows (W5).
@Table(schema = "work", name = "task_item")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class TaskItem {
    @Id
    private UUID id;

    @Column(name = "task_id")
    private UUID taskId;

    private int variantNo;
    private int ordinal;

    @Enumerated(EnumType.STRING)
    private ItemType itemType;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode prompt;

    private int promptSchemaVersion;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode answerKey;

    @Enumerated(EnumType.STRING)
    private CheckMode checkMode;

    private BigDecimal points;

    @JdbcTypeCode(SqlTypes.ARRAY)
    private String[] criterionCodes;

    private UUID sourceMaterialId;
    private String sourceLabel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id", insertable = false, updatable = false)
    private LearningTask task;
}
