package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One criterion of a rubric version (ARCH-02 §9). */
@Entity
@Table(schema = "assessment", name = "rubric_criterion")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class RubricCriterion {
    @Id
    private UUID id;

    @Column(name = "rubric_version_id")
    private UUID rubricVersionId;

    private String code;
    private String nameUk;
    private String description;
    private String kind;
    private BigDecimal maxPoints;
    private String scoringMode;
    private BigDecimal passMinPoints;
    private int ordinal;
}
