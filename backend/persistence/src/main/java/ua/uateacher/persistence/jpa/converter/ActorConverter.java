package ua.uateacher.persistence.jpa.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Objects;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.util.CanonicalJson;

/** {@code jsonb} ↔ {@link Actor}. */
@Converter
public class ActorConverter implements AttributeConverter<Actor, String> {
    private static final JsonMapper JSON = JsonMapper.shared();

    @Override
    public String convertToDatabaseColumn(Actor value) {
        return Objects.isNull(value) ? null : CanonicalJson.of(value);
    }

    @Override
    public Actor convertToEntityAttribute(String column) {
        return Objects.isNull(column) ? null : JSON.readValue(column, Actor.class);
    }
}
