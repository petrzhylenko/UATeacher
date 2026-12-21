package ua.uateacher.persistence.jpa.entity;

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
import ua.uateacher.common.domain.DeadLetterStatus;

@Entity
@Table(schema = "platform", name = "dead_letter")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class DeadLetter {
    @Id
    private UUID id;

    private UUID messageId;
    private String type;
    private String exchange;
    private String routingKey;
    private String queue;
    private String reason;
    private String body;

    @Enumerated(EnumType.STRING)
    private DeadLetterStatus status;

    private Instant receivedAt;
    private Instant resolvedAt;
}
