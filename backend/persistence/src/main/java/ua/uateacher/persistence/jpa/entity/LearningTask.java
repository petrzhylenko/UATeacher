package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.BlockedReason;
import ua.uateacher.common.domain.StringList;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskOrigin;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TaskType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;
import ua.uateacher.persistence.jpa.converter.StringListConverter;

/**
 * The learning task aggregate root (ARCH-01 §7.1). Status changes only through {@code TaskTransitionService} (W1);
 * content is frozen once the task leaves BACKLOG (W6, also enforced by a trigger on {@code work.task_item}).
 */
@Entity
@Table(schema = "work", name = "learning_task")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class LearningTask {
    @Id
    private UUID id;

    private UUID householdId;

    @Column(name = "board_id")
    private UUID boardId;

    @Column(name = "student_id")
    private UUID studentId;

    @Column(name = "enrollment_id")
    private UUID enrollmentId;

    @Enumerated(EnumType.STRING)
    private TaskType taskType;

    @Enumerated(EnumType.STRING)
    private TaskMode mode;

    @Enumerated(EnumType.STRING)
    private TaskOrigin origin;

    private UUID remedialForTaskId;

    private String titleUk;
    private String descriptionUk;
    private String instructionsUk;

    @Convert(converter = StringListConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private StringList learningObjectives;

    private int difficulty;
    private int priority;
    private int estimatedMinutes;
    private Instant deadline;
    private Instant originalDeadline;

    @Column(name = "rubric_version_id")
    private UUID rubricVersionId;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode completionCriteria;

    @Enumerated(EnumType.STRING)
    private TaskStatus status;

    @Enumerated(EnumType.STRING)
    private BlockedReason blockedReason;

    private int consecutiveFailures;
    private Instant contentFrozenAt;
    private String generatedRef;
    private String promptVersion;

    @JdbcTypeCode(SqlTypes.ARRAY)
    private UUID[] modelInvocationIds;

    /** W3: the competencies whose PROFICIENT level reopens a task blocked for REMEDIATION. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Builder.Default
    private UUID[] remediationCompetencyIds = new UUID[0];

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Integer version;

    /** Competencies the task targets ({@code work.task_competency}). */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(schema = "work", name = "task_competency", joinColumns = @JoinColumn(name = "task_id"))
    @Builder.Default
    private Set<TaskCompetencyRef> competencies = new HashSet<>();

    /** Materials the task is grounded in ({@code work.task_material}). */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(schema = "work", name = "task_material", joinColumns = @JoinColumn(name = "task_id"))
    @Column(name = "material_id")
    @Builder.Default
    private Set<UUID> materialIds = new HashSet<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "board_id", insertable = false, updatable = false)
    private SubjectBoard board;
}
