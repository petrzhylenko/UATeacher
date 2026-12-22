package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** An immutable version of a grade scale with its bands (A2). */
@Entity
@Immutable
@Table(schema = "assessment", name = "grade_scale_version")
@Getter
@NoArgsConstructor
public class GradeScaleVersion {
    @Id
    private UUID id;

    @jakarta.persistence.Column(name = "grade_scale_id")
    private UUID gradeScaleId;

    @jakarta.persistence.ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grade_scale_id", insertable = false, updatable = false)
    private GradeScale gradeScale;

    private int version;
    private String status;
    private BigDecimal passThresholdDefault;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            schema = "assessment",
            name = "grade_scale_band",
            joinColumns = @JoinColumn(name = "grade_scale_version_id"))
    @OrderBy("grade")
    private List<Band> bands = new ArrayList<>();

    @Embeddable
    @Getter
    @NoArgsConstructor
    public static class Band {
        private int grade;
        private BigDecimal minScore;
        private BigDecimal maxScore;
        private String levelLabel;
    }
}
