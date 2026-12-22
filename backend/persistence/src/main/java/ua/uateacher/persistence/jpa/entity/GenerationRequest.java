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
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.TaskGenerationStatus;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskOrigin;
import ua.uateacher.common.domain.TaskType;
import ua.uateacher.persistence.jpa.converter.ActorConverter;

/** A request to generate a task; the durable state of its job (D-103). */
@Entity
@Table(schema = "work", name = "task_generation_request")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class GenerationRequest {
    @Id
    private UUID id;

    private UUID householdId;

    @Column(name = "student_id")
    private UUID studentId;

    @Column(name = "enrollment_id")
    private UUID enrollmentId;

    @Column(name = "lesson_material_id")
    private UUID lessonMaterialId;

    @Enumerated(EnumType.STRING)
    private TaskType taskType;

    @Enumerated(EnumType.STRING)
    private TaskOrigin origin;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private TaskMode mode = TaskMode.TRAINER;

    /** Set for a remedial task requested when this task was blocked (W3). */
    @Column(name = "remedial_for_task_id")
    private UUID remedialForTaskId;

    /** Set for a fresh variant of this Examiner task's items (W5); no new task is created. */
    @Column(name = "variant_of_task_id")
    private UUID variantOfTaskId;

    private int difficulty;

    @Convert(converter = ActorConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private Actor requestedBy;

    @Enumerated(EnumType.STRING)
    private TaskGenerationStatus status;

    private String errorCode;

    @Column(name = "task_id")
    private UUID taskId;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    private Instant finishedAt;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_material_id", insertable = false, updatable = false)
    private LearningMaterial lessonMaterial;
}
