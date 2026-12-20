package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A message a consumer has handled (idempotent consumption, T-01.5.3). */
@Entity
@Table(schema = "platform", name = "inbox_message")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class InboxMessage {
    @EmbeddedId
    private Key id;

    private Instant processedAt;

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private String consumer;
        private UUID messageId;
    }
}
