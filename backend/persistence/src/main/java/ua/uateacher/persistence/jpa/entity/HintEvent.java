package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A Trainer hint given during a draft attempt (T-08.4.2); append-only, refused on Examiner tasks (A5). */
@Entity
@Table(schema = "work", name = "hint_event")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HintEvent {
    @Id
    private UUID id;

    @Column(name = "attempt_id")
    private UUID attemptId;

    @Column(name = "task_item_id")
    private UUID taskItemId;

    private int hintLevel;

    private String contentUk;

    private Instant requestedAt;

    private UUID modelInvocationId;
}
