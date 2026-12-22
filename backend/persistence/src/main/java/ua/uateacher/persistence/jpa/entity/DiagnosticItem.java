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
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.CheckMode;
import ua.uateacher.common.domain.DiagnosticSelector;
import ua.uateacher.common.domain.ItemType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** One generated question of a diagnostic session, with the student's answer once given. */
@Entity
@Table(schema = "assessment", name = "diagnostic_item")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class DiagnosticItem {
    @Id
    private UUID id;

    private UUID sessionId;
    private int ordinal;

    @Column(name = "competency_id")
    private UUID competencyId;

    private int difficulty;

    @Enumerated(EnumType.STRING)
    private ItemType itemType;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode prompt;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode answerKey;

    @Enumerated(EnumType.STRING)
    private CheckMode checkMode;

    private BigDecimal points;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode response;

    private Boolean passed;
    private String generatedRef;

    @Enumerated(EnumType.STRING)
    private DiagnosticSelector.Reason selectionReason;

    private Instant createdAt;
    private Instant answeredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "competency_id", insertable = false, updatable = false)
    private Competency competency;
}
