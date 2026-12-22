package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.ReportStatus;
import ua.uateacher.common.domain.ReportType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** A report: facts from Postgres are the truth, the narrative is optional AI text over them (S-18.2). */
@Entity
@Table(schema = "comms", name = "report")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Report {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;

    @Enumerated(EnumType.STRING)
    private ReportType reportType;

    private Instant periodFrom;
    private Instant periodTo;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode facts;

    private String narrativeUk;
    private String narrativeRef;
    private String narrativeFailure;
    private UUID mediaAssetId;

    @Enumerated(EnumType.STRING)
    private ReportStatus status;

    private UUID requestedByParentId;
    private Instant createdAt;
}
