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
import ua.uateacher.common.domain.AttemptStatus;

/** One try at a task (ARCH-01 §7.1); at most one DRAFT per task. */
@Entity
@Table(schema = "work", name = "task_attempt")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class TaskAttempt {
    @Id
    private UUID id;

    @Column(name = "task_id")
    private UUID taskId;

    private int attemptNo;
    private int variantNo;

    @Enumerated(EnumType.STRING)
    private AttemptStatus status;

    private UUID learningSessionId;
    private Instant startedAt;
    private Instant submittedAt;
    private int hintsUsed;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id", insertable = false, updatable = false)
    private LearningTask task;
}
