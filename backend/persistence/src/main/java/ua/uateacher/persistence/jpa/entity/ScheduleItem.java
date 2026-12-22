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
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.uateacher.common.domain.ScheduleItemStatus;
import ua.uateacher.common.domain.ScheduleItemType;

/** A planned block of the student's day (ARCH-01 §9); never rewritten once planned, only its status moves (P2). */
@Entity
@Table(schema = "planning", name = "schedule_item")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleItem {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;

    @Enumerated(EnumType.STRING)
    private ScheduleItemType itemType;

    @Column(name = "subject_id")
    private UUID subjectId;

    @Column(name = "task_id")
    private UUID taskId;

    private UUID competencyId;
    private Instant startsAt;
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    private ScheduleItemStatus status;

    private UUID rescheduledFromId;
    private UUID createdByPlanRunId;
    private boolean lockedByParent;
    private Instant actualStartedAt;
    private Instant actualEndedAt;
    private Integer actualActiveSeconds;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id", insertable = false, updatable = false)
    private LearningTask task;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subject_id", insertable = false, updatable = false)
    private Subject subject;
}
