package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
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
import org.hibernate.annotations.UpdateTimestamp;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.DependencyOrigin;
import ua.uateacher.persistence.jpa.converter.ActorConverter;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;
import ua.uateacher.persistence.jpa.converter.StringListConverter;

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
    private UUID competencyId;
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
