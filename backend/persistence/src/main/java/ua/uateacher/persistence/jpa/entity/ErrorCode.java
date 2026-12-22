package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** An error-taxonomy entry; a null subject means it applies to every subject. */
@Entity
@Immutable
@Table(schema = "assessment", name = "error_code")
@Getter
@NoArgsConstructor
public class ErrorCode {
    @Id
    private String code;

    private UUID subjectId;
    private String category;
    private String nameUk;
    private String description;
    private String status;
}
