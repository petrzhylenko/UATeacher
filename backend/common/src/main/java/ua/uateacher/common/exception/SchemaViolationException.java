package ua.uateacher.common.exception;

import java.util.List;

public class SchemaViolationException extends RuntimeException {
    private final List<String> errors;

    public SchemaViolationException(String schema, List<String> errors) {
        super("Payload does not match " + schema + ": "
                + String.join("; ", errors.subList(0, Math.min(5, errors.size()))));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}
