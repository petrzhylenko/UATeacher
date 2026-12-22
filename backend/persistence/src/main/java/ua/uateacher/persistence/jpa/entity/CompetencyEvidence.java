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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.uateacher.common.domain.EvidenceSource;
import ua.uateacher.common.domain.EvidenceStatus;

/** One append-only observation of a competency (ARCH-01 §5.1); only the revocation fields change (K1). */
@Entity
@Table(schema = "knowledge", name = "competency_evidence")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class CompetencyEvidence {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;

    @Column(name = "competency_id")
    private UUID competencyId;

    @Enumerated(EnumType.STRING)
    private EvidenceSource sourceType;

    private UUID sourceId;
    private BigDecimal score;
    private int difficulty;
    private BigDecimal independence;
    private String exerciseType;
    private boolean demonstratesUnderstanding;
    private BigDecimal weightOverride;
    private Instant observedAt;
    private String inputsVersion;

    @Enumerated(EnumType.STRING)
    private EvidenceStatus status;

    private Instant revokedAt;
    private String revokedReason;
    private UUID revokedBySourceId;
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "competency_id", insertable = false, updatable = false)
    private Competency competency;
}
