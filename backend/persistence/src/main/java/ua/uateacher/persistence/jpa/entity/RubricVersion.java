package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.uateacher.common.domain.RubricVersionStatus;

/** A rubric version (ARCH-02 §9); immutable once ACTIVE (A2). Its rubric's subject and task type are joined. */
@Entity
@Table(schema = "assessment", name = "rubric_version")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class RubricVersion {
    @Id
    private UUID id;

    @Column(name = "rubric_id")
    private UUID rubricId;

    private int version;

    @Enumerated(EnumType.STRING)
    private RubricVersionStatus status;

    private String createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rubric_id", insertable = false, updatable = false)
    private Rubric rubric;

    @OneToMany(fetch = FetchType.LAZY)
    @JoinColumn(name = "rubric_version_id", insertable = false, updatable = false)
    @OrderBy("ordinal")
    @Builder.Default
    private List<RubricCriterion> criteria = new ArrayList<>();
}
