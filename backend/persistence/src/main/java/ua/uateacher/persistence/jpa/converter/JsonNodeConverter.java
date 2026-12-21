package ua.uateacher.persistence.jpa.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Objects;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code jsonb} ↔ {@link JsonNode}. Pair with {@code @ColumnTransformer(write = "?::jsonb")}. */
@Converter
public class JsonNodeConverter implements AttributeConverter<JsonNode, String> {
    private static final JsonMapper JSON = JsonMapper.shared();

    @Override
    public String convertToDatabaseColumn(JsonNode value) {
        return Objects.isNull(value) ? null : JSON.writeValueAsString(value);
    }

    @Override
    public JsonNode convertToEntityAttribute(String column) {
        return Objects.isNull(column) ? null : JSON.readTree(column);
    }
}
