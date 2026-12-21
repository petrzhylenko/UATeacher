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
import ua.uateacher.common.domain.DocumentVersionStatus;

@Entity
@Table(schema = "platform", name = "document_version")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class DocumentVersion {
    @Id
    private UUID id;

    @Column(name = "document_id")
    private UUID documentId;

    private int versionNo;

    @Column(name = "media_asset_id")
    private UUID mediaAssetId;

    private String sha256;
    private Integer pageCount;

    @Enumerated(EnumType.STRING)
    private DocumentVersionStatus status;

    private String statusReason;
    private Boolean hasTextLayer;
    private Boolean ocrRequired;
    private String parsedRef;
    private UUID uploadedByParentId;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id", insertable = false, updatable = false)
    private Document document;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "media_asset_id", insertable = false, updatable = false)
    private MediaAsset mediaAsset;
}
