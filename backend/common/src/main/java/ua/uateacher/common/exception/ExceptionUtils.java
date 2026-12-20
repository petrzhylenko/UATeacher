package ua.uateacher.common.exception;

import java.util.List;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

/**
 * The one way to raise an expected failure: builds a {@link DomainException} from an {@link ErrorCode} and logs it
 * (expected failures at INFO, so a request's story can be followed in the logs without stack traces).
 *
 * <pre>{@code
 * throwIf(v.getStatus() != DRAFT, ErrorCode.CURRICULUM_VERSION_IMMUTABLE);
 * repo.findById(id).orElseThrow(() -> notFound("Document"));
 * }</pre>
 */
@Slf4j
@UtilityClass
public class ExceptionUtils {
    /** Builds and logs the exception, for {@code orElseThrow} and {@code throw}. */
    public DomainException exception(ErrorCode code, Object... args) {
        return exception(code, List.of(), args);
    }

    public DomainException exception(ErrorCode code, List<FieldViolation> violations, Object... args) {
        DomainException e = new DomainException(code, violations, args);
        if (violations.isEmpty()) log.info("Rejected with {}: {}", code.code(), e.getMessage());
        else log.info("Rejected with {}: {} {}", code.code(), e.getMessage(), violations);
        return e;
    }

    public void throwException(ErrorCode code, Object... args) {
        throw exception(code, args);
    }

    public void throwIf(boolean condition, ErrorCode code, Object... args) {
        if (condition) throw exception(code, args);
    }

    public DomainException notFound(String what) {
        return exception(ErrorCode.RESOURCE_NOT_FOUND, what);
    }

    public DomainException stale() {
        return exception(ErrorCode.STALE_VERSION);
    }

    /** {@code VALIDATION_FAILED} with one field error. */
    public DomainException invalid(String field, String fieldCode) {
        return exception(ErrorCode.VALIDATION_FAILED, List.of(new FieldViolation(field, fieldCode)));
    }

    public void throwIfInvalid(boolean condition, String field, String fieldCode) {
        if (condition) throw invalid(field, fieldCode);
    }

    /** Throws {@code code} with the collected field errors, if there are any. */
    public void throwIfViolations(List<FieldViolation> violations, ErrorCode code, Object... args) {
        if (!violations.isEmpty()) throw exception(code, violations, args);
    }
}
