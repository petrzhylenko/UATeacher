package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(schema = "assessment", name = "grade_scale")
@Getter
@NoArgsConstructor
public class GradeScale {
    @Id
    private UUID id;

    private String code;
    private String name;
}
