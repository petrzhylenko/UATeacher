package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;
import tools.jackson.databind.JsonNode;
import ua.uateacher.persistence.jpa.converter.JsonNodeConverter;

/** The student's answer to one item in an attempt; changeable only while the attempt is a DRAFT (DB trigger). */
@Entity
@Table(schema = "work", name = "attempt_item_response")
@IdClass(AttemptItemResponse.Key.class)
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class AttemptItemResponse {
    @Id
    @Column(name = "attempt_id")
    private UUID attemptId;

    @Id
    @Column(name = "task_item_id")
    private UUID taskItemId;

    @Convert(converter = JsonNodeConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    private JsonNode response;

    private UUID mediaAssetId;
    private String transcript;
    private String ocrText;
    private BigDecimal ocrConfidence;
    private Instant answeredAt;

    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID attemptId;
        private UUID taskItemId;
    }
}
