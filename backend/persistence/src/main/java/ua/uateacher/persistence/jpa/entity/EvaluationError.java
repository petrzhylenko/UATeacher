package ua.uateacher.persistence.jpa.entity;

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
import org.hibernate.annotations.Immutable;
import ua.uateacher.common.domain.ErrorSeverity;

@Entity
@Immutable
@Table(schema = "assessment", name = "evaluation_error")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationError {
    @Id
    private UUID id;

    private UUID evaluationId;

    @jakarta.persistence.Column(name = "error_code")
    private String errorCode;

    private UUID taskItemId;
    private String otherDescription;
    private String quote;
    private String correction;
    private String explanationUk;

    @Enumerated(EnumType.STRING)
    private ErrorSeverity severity;

    private UUID competencyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "error_code", referencedColumnName = "code", insertable = false, updatable = false)
    private ErrorCode code;
}
