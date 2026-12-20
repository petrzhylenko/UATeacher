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
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.RunStatus;
import ua.uateacher.persistence.jpa.converter.ActorConverter;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;
import ua.uateacher.persistence.jpa.converter.StringListConverter;

@Entity
@Table(schema = "content", name = "extraction_run")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ExtractionRun {
    @Id
    private UUID id;
    private UUID householdId;
    private UUID documentVersionId;
    @Enumerated(EnumType.STRING)
    private ExtractionKind kind;
    private String promptVersion;
    @Enumerated(EnumType.STRING)
    private RunStatus status;
    private int chunksTotal;
    private int chunksDone;
    private int chunksFailed;
    private int proposalsCreated;
    private String errorCode;
    private Instant startedAt;
    private Instant finishedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_version_id", insertable = false, updatable = false)
    private DocumentVersion documentVersion;
}
