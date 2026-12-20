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
import ua.uateacher.common.domain.MaterialKind;
import ua.uateacher.common.domain.MaterialStatus;
import ua.uateacher.persistence.jpa.converter.ActorConverter;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;
import ua.uateacher.persistence.jpa.converter.StringListConverter;

@Entity
@Table(schema = "content", name = "learning_material")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class LearningMaterial {
    @Id
    private UUID id;
    private UUID householdId;
    private UUID documentVersionId;
    private UUID subjectId;
    private Integer grade;
    private UUID parentMaterialId;
    @Enumerated(EnumType.STRING)
    private MaterialKind kind;
    private String title;
    private String label;
    private int ordinal;
    private int firstPage;
    private int lastPage;
    private String textContent;
    private String summary;
    @Enumerated(EnumType.STRING)
    private MaterialStatus status;
    private UUID createdFromProposalId;
    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_version_id", insertable = false, updatable = false)
    private DocumentVersion documentVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subject_id", insertable = false, updatable = false)
    private Subject subject;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_material_id", insertable = false, updatable = false)
    private LearningMaterial parentMaterial;

    /** Competencies the material teaches ({@code content.material_competency}). */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            schema = "content",
            name = "material_competency",
            joinColumns = @JoinColumn(name = "material_id"),
            inverseJoinColumns = @JoinColumn(name = "competency_id"))
    @Builder.Default
    private Set<Competency> competencies = new HashSet<>();
}
