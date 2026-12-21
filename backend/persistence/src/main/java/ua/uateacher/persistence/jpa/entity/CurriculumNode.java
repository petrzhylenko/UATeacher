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
import ua.uateacher.common.domain.NodeType;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

@Entity
@Table(schema = "curriculum", name = "curriculum_node")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class CurriculumNode {
    @Id
    private UUID id;

    @Column(name = "curriculum_subject_id")
    private UUID curriculumSubjectId;

    @Column(name = "parent_id")
    private UUID parentId;

    @Enumerated(EnumType.STRING)
    private NodeType nodeType;

    private String title;
    private int ordinal;
    private Integer grade;
    private String path;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode sourceRef;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "curriculum_subject_id", insertable = false, updatable = false)
    private CurriculumSubject curriculumSubject;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", insertable = false, updatable = false)
    private CurriculumNode parent;
}
