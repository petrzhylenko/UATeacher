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
import org.hibernate.annotations.CreationTimestamp;
import ua.uateacher.common.domain.DependencyOrigin;

@Entity
@Table(schema = "curriculum", name = "competency_dependency")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class CompetencyDependency {
    @Id
    private UUID id;

    @Column(name = "competency_id")
    private UUID competencyId;

    @Column(name = "prerequisite_id")
    private UUID prerequisiteId;

    private String strength;

    @Enumerated(EnumType.STRING)
    private DependencyOrigin origin;

    private UUID approvedByParentId;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "competency_id", insertable = false, updatable = false)
    private Competency competency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prerequisite_id", insertable = false, updatable = false)
    private Competency prerequisite;
}
