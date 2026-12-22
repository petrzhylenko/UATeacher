package ua.uateacher.persistence.jpa.entity;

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
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.PlanRunStatus;
import ua.uateacher.common.domain.PlanTrigger;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** One execution of the deterministic planner (ARCH-01 §9); idempotent per inputs hash (P3). */
@Entity
@Table(schema = "planning", name = "plan_run")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class PlanRun {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID studentId;

    @Enumerated(EnumType.STRING)
    private PlanTrigger trigger;

    private UUID triggerRef;
    private String inputsHash;
    private String algorithmVersion;
    private Instant horizonFrom;
    private Instant horizonTo;

    @Enumerated(EnumType.STRING)
    private PlanRunStatus status;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode summary;

    private String aiExplanationUk;
    private Instant startedAt;
    private Instant finishedAt;
}
