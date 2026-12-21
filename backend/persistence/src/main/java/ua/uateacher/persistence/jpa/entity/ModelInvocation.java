package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(schema = "ai", name = "model_invocation")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ModelInvocation {
    @Id
    private UUID id;

    private UUID householdId;
    private String agent;
    private String purpose;
    private String provider;
    private String model;
    private String promptVersion;
    private String promptHash;
    private String schemaVersion;
    private String servedModel;
    private String effort;
    private int attempt;
    private Integer sampleIndex;
    private Integer inputTokens;
    private Integer outputTokens;
    private Integer cacheReadTokens;
    private Integer cacheWriteTokens;
    private BigDecimal costUsd;
    private Integer latencyMs;
    private String status;
    private String stopReason;
    private String refusalCategory;
    private String providerRequestId;
    private String relatedEntityType;
    private UUID relatedEntityId;
    private String traceRef;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;
}
