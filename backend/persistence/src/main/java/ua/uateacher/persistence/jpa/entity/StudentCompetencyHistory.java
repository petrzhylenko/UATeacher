package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import ua.uateacher.common.domain.MasteryChangeCause;
import ua.uateacher.common.domain.MasteryLevel;

/** Append-only snapshot of a projection row, on every level change and on rebuilds (K4). */
@Entity
@Immutable
@Table(schema = "knowledge", name = "student_competency_history")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentCompetencyHistory {
    @Id
    private UUID id;

    private UUID studentId;
    private UUID competencyId;

    @Enumerated(EnumType.STRING)
    private MasteryLevel level;

    private BigDecimal masteryScore;
    private BigDecimal confidence;
    private boolean decaying;
    private String algorithmVersion;

    @Enumerated(EnumType.STRING)
    private MasteryChangeCause cause;

    private UUID causeEvidenceId;
    private Instant recordedAt;
}
