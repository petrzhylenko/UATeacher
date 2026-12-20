package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.invalid;

import java.util.Objects;
import lombok.experimental.UtilityClass;

@UtilityClass
public class ValidationUtils {
    /** The enum constant named by {@code value}, or {@code VALIDATION_FAILED} with {@code field: UNKNOWN}. */
    public <E extends Enum<E>> E parseEnum(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, Objects.requireNonNullElse(value, "").strip());
        } catch (IllegalArgumentException e) {
            throw invalid(field, "UNKNOWN");
        }
    }
}
