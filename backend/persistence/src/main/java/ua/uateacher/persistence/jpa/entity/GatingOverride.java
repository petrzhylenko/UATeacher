package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The parent unblocks work on a competency despite an unmet prerequisite (Q-A2); access only, never mastery. */
@Entity
@Table(schema = "knowledge", name = "gating_override")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class GatingOverride {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;

    @Column(name = "competency_id")
    private UUID competencyId;

    private UUID grantedByParentId;
    private String reason;
    private Instant validFrom;
    private Instant validTo;
    private Instant revokedAt;
    private UUID revokedByParentId;
    private UUID createdFromParentCommandId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "competency_id", insertable = false, updatable = false)
    private Competency competency;

    public boolean activeAt(Instant now) {
        return Objects.isNull(revokedAt)
                && !validFrom.isAfter(now)
                && (Objects.isNull(validTo) || validTo.isAfter(now));
    }
}
