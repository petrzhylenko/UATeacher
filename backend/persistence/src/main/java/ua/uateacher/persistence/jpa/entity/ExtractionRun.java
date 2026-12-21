package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.RunStatus;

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

    @Column(name = "document_version_id")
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
