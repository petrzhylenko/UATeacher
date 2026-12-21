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
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

@Entity
@Table(schema = "curriculum", name = "competency")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Competency {
    @Id
    private UUID id;

    @Column(name = "curriculum_subject_id")
    private UUID curriculumSubjectId;

    @Column(name = "node_id")
    private UUID nodeId;

    private String code;
    private String statement;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode expectedOutcomes;

    private int grade;
    private UUID lineageKey;
    private UUID sourceDocumentVersionId;
    private int sourcePage;
    private String sourceQuote;

    @Enumerated(EnumType.STRING)
    private CurriculumVersionStatus status;

    private UUID createdFromProposalId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "curriculum_subject_id", insertable = false, updatable = false)
    private CurriculumSubject curriculumSubject;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "node_id", insertable = false, updatable = false)
    private CurriculumNode node;
}
