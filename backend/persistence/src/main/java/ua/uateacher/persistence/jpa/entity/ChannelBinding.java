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
import ua.uateacher.common.domain.BindingStatus;
import ua.uateacher.common.domain.Channel;

/** A parent's Telegram chat, bound with a one-time pairing code (S-18.1). */
@Entity
@Table(schema = "iam", name = "channel_binding")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ChannelBinding {
    @Id
    private UUID id;

    private UUID householdId;

    @Column(name = "parent_id")
    private UUID parentId;

    @Enumerated(EnumType.STRING)
    private Channel channel;

    private String externalUserId;
    private String chatId;

    @Enumerated(EnumType.STRING)
    private BindingStatus status;

    private String pairingCodeHash;
    private Instant pairingExpiresAt;
    private Instant createdAt;
    private Instant verifiedAt;
    private Instant revokedAt;

    @Version
    private int version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", insertable = false, updatable = false)
    private Parent parent;
}
