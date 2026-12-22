package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import org.hibernate.annotations.ColumnTransformer;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.Channel;
import ua.uateacher.common.domain.NotificationStatus;
import ua.uateacher.common.domain.NotificationType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** One message to one parent's binding, deduplicated by key and retried until sent (S-18.1). */
@Entity
@Table(schema = "comms", name = "notification")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Notification {
    @Id
    private UUID id;

    private UUID householdId;
    private UUID recipientParentId;

    @Column(name = "binding_id")
    private UUID bindingId;

    @Enumerated(EnumType.STRING)
    private Channel channel;

    @Enumerated(EnumType.STRING)
    private NotificationType notificationType;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode payload;

    private String body;
    private String dedupKey;

    @Enumerated(EnumType.STRING)
    private NotificationStatus status;

    private int attempts;
    private Instant nextAttemptAt;
    private String lastError;
    private Instant sentAt;
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "binding_id", insertable = false, updatable = false)
    private ChannelBinding binding;
}
