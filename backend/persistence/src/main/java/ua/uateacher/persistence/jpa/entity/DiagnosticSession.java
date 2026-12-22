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
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ua.uateacher.common.domain.DiagnosticStatus;

/** The student's initial assessment of one enrolled subject (ARCH-01 §6.3). */
@Entity
@Table(schema = "assessment", name = "diagnostic_session")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class DiagnosticSession {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;

    @Column(name = "enrollment_id")
    private UUID enrollmentId;

    @Enumerated(EnumType.STRING)
    private DiagnosticStatus status;

    private int itemBudget;
    private String selectionAlgorithmVersion;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "preferred_node_ids")
    private UUID[] preferredNodeIds;

    private Instant selfReportedAt;
    private Instant generatingSince;
    private String failureCode;
    private Instant startedAt;
    private Instant completedAt;

    @Version
    private int version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "enrollment_id", insertable = false, updatable = false)
    private Enrollment enrollment;
}
