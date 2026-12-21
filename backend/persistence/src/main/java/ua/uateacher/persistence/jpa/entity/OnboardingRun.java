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
import jakarta.persistence.Version;
import java.time.Instant;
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
import ua.uateacher.common.domain.OnboardingRunStatus;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
/** One run of the onboarding wizard (ARCH-11 §5.1); {@code steps} holds the drafts until completion or discard. */
@Entity
@Table(schema = "profile", name = "onboarding_run")
public class OnboardingRun {
    @Id
    private UUID id;

    @Column(name = "household_id")
    private UUID householdId;

    @Enumerated(EnumType.STRING)
    private OnboardingRunStatus status;

    /** {@code {STEP: {status, data, errors, savedAt, savedByParentId}}}; never a plain-text password (D-75). */
    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode steps;

    @Column(name = "student_id")
    private UUID studentId;

    @Column(name = "started_by_parent_id")
    private UUID startedByParentId;

    @Column(name = "completed_by_parent_id")
    private UUID completedByParentId;

    private Instant startedAt;
    private Instant completedAt;
    private Instant discardedAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "household_id", insertable = false, updatable = false)
    private Household household;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", insertable = false, updatable = false)
    private Student student;
}
