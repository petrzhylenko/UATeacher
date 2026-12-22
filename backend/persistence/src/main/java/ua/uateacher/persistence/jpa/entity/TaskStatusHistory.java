package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.Immutable;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.common.domain.TransitionReason;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** Append-only status history of a task (W1); a trigger rejects UPDATE and DELETE. */
@Entity
@Immutable // Append-only (W1).
@Table(schema = "work", name = "task_status_history")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class TaskStatusHistory {
    @Id
    private UUID id;

    @Column(name = "task_id")
    private UUID taskId;

    @Enumerated(EnumType.STRING)
    private TaskStatus fromStatus;

    @Enumerated(EnumType.STRING)
    private TaskStatus toStatus;

    @Enumerated(EnumType.STRING)
    private ActorType actorType;

    private String actorId;

    @Enumerated(EnumType.STRING)
    private TransitionReason reason;

    private UUID attemptId;
    private UUID evaluationId;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode details;

    private Instant occurredAt;
}
