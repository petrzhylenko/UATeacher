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
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.MediaKind;
import ua.uateacher.common.domain.Retention;
import ua.uateacher.persistence.jpa.converter.ActorConverter;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;
import ua.uateacher.persistence.jpa.converter.StringListConverter;

@Entity
@Table(schema = "platform", name = "media_asset")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class MediaAsset {
    @Id
    private UUID id;
    private UUID householdId;
    @Enumerated(EnumType.STRING)
    private MediaKind kind;
    private String bucket;
    private String objectKey;
    private String contentType;
    private long sizeBytes;
    private String sha256;
    @Enumerated(EnumType.STRING)
    private Retention retentionClass;
    private Instant deleteAfter;
    private Instant deletedAt;
    @Convert(converter = ActorConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private Actor createdByActor;
    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "household_id", insertable = false, updatable = false)
    private Household household;
}
