package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

@Entity
@Table(schema = "iam", name = "user_account")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class UserAccount {
    @Id
    private UUID id;

    @Column(name = "household_id")
    private UUID householdId;

    private String username;
    private String passwordHash;
    private String role;
    private byte[] totpSecretEnc;
    private String status;
    private Instant lastLoginAt;

    /** Failures since the last success or lockout; 5 → locked (ARCH-05 §5.1). */
    private int failedLoginCount;

    /** How many lockouts in a row: each one doubles the next lockout. */
    private int lockoutLevel;

    private Instant lockedUntil;

    /** The last accepted TOTP time step, so a code cannot be used twice. */
    private Long totpLastStep;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "household_id", insertable = false, updatable = false)
    private Household household;
}
