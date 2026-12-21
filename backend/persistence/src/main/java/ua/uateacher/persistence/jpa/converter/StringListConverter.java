package ua.uateacher.persistence.jpa.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.StringList;

/** {@code jsonb} array of strings ↔ {@link StringList}. */
@Converter
public class StringListConverter implements AttributeConverter<StringList, String> {
    private static final JsonMapper JSON = JsonMapper.shared();

    @Override
    public String convertToDatabaseColumn(StringList value) {
        return JSON.writeValueAsString(Objects.isNull(value) ? List.of() : value.values());
    }

    @Override
    public StringList convertToEntityAttribute(String column) {
        return Objects.isNull(column)
                ? StringList.of(List.of())
                : new StringList(List.of(JSON.readValue(column, String[].class)));
    }
}
