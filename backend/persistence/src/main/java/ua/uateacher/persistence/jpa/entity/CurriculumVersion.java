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
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import ua.uateacher.common.domain.CurriculumVersionStatus;

@Entity
@Table(schema = "curriculum", name = "curriculum_version")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class CurriculumVersion {
    @Id
    private UUID id;

    @Column(name = "curriculum_id")
    private UUID curriculumId;

    private String editionLabel;

    @Enumerated(EnumType.STRING)
    private CurriculumVersionStatus status;

    @Column(name = "source_document_version_id")
    private UUID sourceDocumentVersionId;

    private Instant activatedAt;
    private UUID activatedByParentId;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "curriculum_id", insertable = false, updatable = false)
    private Curriculum curriculum;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_document_version_id", insertable = false, updatable = false)
    private DocumentVersion sourceDocumentVersion;
}
