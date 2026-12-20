package ua.uateacher.common.exception;

import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Base of all expected failures; built through {@link ExceptionUtils} from an {@link ErrorCode}. The detail is
 * English, for developers, and never contains personal data.
 */
public class DomainException extends RuntimeException {
    private final ErrorCode errorCode;
    private final List<FieldViolation> violations;

    public DomainException(ErrorCode errorCode, List<FieldViolation> violations, Object... args) {
        super(errorCode.format(args));
        this.errorCode = errorCode;
        this.violations = List.copyOf(violations);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public HttpStatus status() {
        return errorCode.getStatus();
    }

    public String code() {
        return errorCode.code();
    }

    public List<FieldViolation> violations() {
        return violations;
    }
}
