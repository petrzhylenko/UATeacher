package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.common.domain.ProposalType;
import ua.uateacher.common.domain.StringList;
import ua.uateacher.persistence.jpa.converter.ActorConverter;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;
import ua.uateacher.persistence.jpa.converter.StringListConverter;

@Entity
@Table(schema = "content", name = "proposal")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Proposal {
    @Id
    private UUID id;
    private UUID householdId;
    private UUID documentVersionId;
    private UUID extractionRunId;
    @Enumerated(EnumType.STRING)
    private ProposalType proposalType;
    private int ordinal;
    @Enumerated(EnumType.STRING)
    private ProposalStatus status;
    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode payload;
    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode editedPayload;
    private int sourcePage;
    private String sourceQuote;
    private boolean quoteVerified;
    private BigDecimal confidence;
    @Convert(converter = StringListConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private StringList issues;
    private UUID modelInvocationId;
    private UUID appliedEntityId;
    private UUID decidedByParentId;
    private Instant decidedAt;
    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;
    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_version_id", insertable = false, updatable = false)
    private DocumentVersion documentVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "extraction_run_id", insertable = false, updatable = false)
    private ExtractionRun extractionRun;

    /** What gets applied: the parent's edit if there is one. */
    public JsonNode effectivePayload() {
        return editedPayload != null ? editedPayload : payload;
    }
}
