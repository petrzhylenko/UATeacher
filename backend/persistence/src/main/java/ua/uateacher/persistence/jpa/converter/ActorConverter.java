package ua.uateacher.persistence.jpa.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.util.CanonicalJson;

/** {@code jsonb} ↔ {@link Actor}. */
@Converter
public class ActorConverter implements AttributeConverter<Actor, String> {
    private static final JsonMapper JSON = JsonMapper.shared();

    @Override
    public String convertToDatabaseColumn(Actor value) {
        return value == null ? null : CanonicalJson.of(value);
    }

    @Override
    public Actor convertToEntityAttribute(String column) {
        return column == null ? null : JSON.readValue(column, Actor.class);
    }
}
