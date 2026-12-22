package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Objects;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A row of {@code work.task_competency}. */
@Embeddable
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class TaskCompetencyRef {
    @Column(name = "competency_id")
    private UUID competencyId;

    @Column(name = "is_primary")
    private boolean primary;

    @Override
    public boolean equals(Object o) {
        return o instanceof TaskCompetencyRef r && Objects.equals(competencyId, r.competencyId);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(competencyId);
    }
}
