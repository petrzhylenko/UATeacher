package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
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
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** Append-only: rows are inserted, never updated or deleted (a database trigger enforces it, E7). */
@Entity
@Table(schema = "platform", name = "audit_log")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogEntry {
    @Id
    private UUID id;

    @Column(insertable = false, updatable = false)
    private Long seq;

    private UUID householdId;
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    private ActorType actorType;

    private String actorId;
    private String action;
    private String entityType;
    private UUID entityId;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode details;

    private String reason;
    private UUID correlationId;
    private String prevHash;
    private String hash;
}
