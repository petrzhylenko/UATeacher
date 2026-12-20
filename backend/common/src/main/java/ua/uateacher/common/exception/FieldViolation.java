package ua.uateacher.common.exception;

import java.util.Map;

/** One field error in a problem response: {@code {field, code, params}} (ARCH-06 §3.5). */
public record FieldViolation(String field, String code, Map<String, Object> params) {
    public FieldViolation(String field, String code) {
        this(field, code, Map.of());
    }
}
