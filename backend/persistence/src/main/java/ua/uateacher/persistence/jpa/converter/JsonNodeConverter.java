package ua.uateacher.persistence.jpa.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code jsonb} ↔ {@link JsonNode}. Pair with {@code @ColumnTransformer(write = "?::jsonb")}. */
@Converter
public class JsonNodeConverter implements AttributeConverter<JsonNode, String> {
    private static final JsonMapper JSON = JsonMapper.shared();

    @Override
    public String convertToDatabaseColumn(JsonNode value) {
        return value == null ? null : JSON.writeValueAsString(value);
    }

    @Override
    public JsonNode convertToEntityAttribute(String column) {
        return column == null ? null : JSON.readTree(column);
    }
}
