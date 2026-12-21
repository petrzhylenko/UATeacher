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
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.uateacher.common.domain.ConsentType;

@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(schema = "profile", name = "consent")
public class Consent {
    @Id
    private UUID id;

    @Column(name = "student_id")
    private UUID studentId;

    @Column(name = "granted_by_parent_id")
    private UUID grantedByParentId;

    @Enumerated(EnumType.STRING)
    private ConsentType consentType;

    private String consentTextVersion;
    private Instant grantedAt;
    private Instant revokedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", insertable = false, updatable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "granted_by_parent_id", insertable = false, updatable = false)
    private Parent grantedByParent;
}
