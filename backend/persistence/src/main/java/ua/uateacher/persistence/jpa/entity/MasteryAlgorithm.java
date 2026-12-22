package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import tools.jackson.databind.JsonNode;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** A versioned set of mastery constants (ARCH-01 §5.2); a new ACTIVE version triggers a full rebuild (K4). */
@Entity
@Immutable
@Table(schema = "knowledge", name = "mastery_algorithm")
@Getter
@NoArgsConstructor
public class MasteryAlgorithm {
    @Id
    private String version;

    @Convert(converter = JsonNodeConverter.class)
    private JsonNode parameters;

    private String status;
    private Instant activatedAt;
}
