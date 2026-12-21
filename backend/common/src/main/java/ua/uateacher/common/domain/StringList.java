package ua.uateacher.common.domain;

import java.util.List;
import java.util.Objects;

/** A list of strings stored as a JSON array (jsonb), e.g. the issue codes of a proposal. */
public record StringList(List<String> values) {
    public StringList {
        values = Objects.isNull(values) ? List.of() : List.copyOf(values);
    }

    public static StringList of(List<String> values) {
        return new StringList(values);
    }

    public boolean contains(String value) {
        return values.contains(value);
    }
}
