package ua.uateacher.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import ua.uateacher.common.exception.DomainException;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.common.security.RequestContext;

/** RFC 9457 problem+json with a stable {@code code} (T-01.3.4, D-44). */
@RestControllerAdvice
@Slf4j
public class ProblemHandler {
    @ExceptionHandler(DomainException.class)
    ResponseEntity<ProblemDetail> domain(DomainException e, HttpServletRequest req) {
        return build(e.status(), e.code(), e.getMessage(), e.violations(), req);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> beanValidation(MethodArgumentNotValidException e, HttpServletRequest req) {
        List<FieldViolation> v = e.getBindingResult().getFieldErrors().stream()
                .map(fe -> new FieldViolation(fe.getField(), toCode(fe.getCode())))
                .toList();
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation failed", v, req);
    }

    /**
     * Constraints of the generated API interfaces on query/form parameters ({@code @Min}, {@code @Max}, ...) and on
     * request bodies validated as method arguments.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ProblemDetail> methodValidation(HandlerMethodValidationException e, HttpServletRequest req) {
        List<FieldViolation> v = new ArrayList<>();
        for (ParameterValidationResult r : e.getParameterValidationResults()) {
            if (r instanceof ParameterErrors errors) {
                errors.getFieldErrors().forEach(fe -> v.add(new FieldViolation(fe.getField(), toCode(fe.getCode()))));
            } else {
                String field = r.getMethodParameter().getParameterName();
                r.getResolvableErrors().forEach(err -> v.add(new FieldViolation(field, toCode(lastCode(err)))));
            }
        }
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation failed", v, req);
    }

    /**
     * Parameter constraints of the generated API interfaces, which carry {@code @Validated}: method validation
     * reports them as constraint violations ({@code listProposals.size} → field {@code size}).
     */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> constraintViolation(ConstraintViolationException e, HttpServletRequest req) {
        List<FieldViolation> v = e.getConstraintViolations().stream()
                .map(cv -> new FieldViolation(
                        lastNode(cv.getPropertyPath()),
                        toCode(cv.getConstraintDescriptor()
                                .getAnnotation()
                                .annotationType()
                                .getSimpleName())))
                .toList();
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation failed", v, req);
    }

    /** A missing {@code If-Match} is 428 (optimistic concurrency, ARCH-06 §3.6); other missing headers are 400. */
    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ProblemDetail> missingHeader(MissingRequestHeaderException e, HttpServletRequest req) {
        if (HttpHeaders.IF_MATCH.equalsIgnoreCase(e.getHeaderName()))
            return build(
                    HttpStatus.PRECONDITION_REQUIRED,
                    "PRECONDITION_REQUIRED",
                    "If-Match with the current version is required",
                    List.of(),
                    req);
        return build(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed request", List.of(), req);
    }

    /** A query or form value of the wrong type (e.g. an unknown enum constant) is a field error; a bad path id is not. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> typeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest req) {
        if (e.getParameter().hasParameterAnnotation(PathVariable.class))
            return build(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed request", List.of(), req);
        return build(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                List.of(new FieldViolation(e.getName(), "UNKNOWN")),
                req);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class,
        MissingServletRequestPartException.class
    })
    ResponseEntity<ProblemDetail> malformed(Exception e, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed request", List.of(), req);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ProblemDetail> tooLarge(Exception e, HttpServletRequest req) {
        return build(HttpStatus.CONTENT_TOO_LARGE, "UPLOAD_TOO_LARGE", "Upload too large", List.of(), req);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> stale(Exception e, HttpServletRequest req) {
        return build(
                HttpStatus.PRECONDITION_FAILED, "STALE_VERSION", "The resource was changed meanwhile", List.of(), req);
    }

    /** Spring MVC's own errors (unknown path, wrong method, unsupported media type, ...) keep their status. */
    @ExceptionHandler({
        org.springframework.web.ErrorResponseException.class,
        org.springframework.web.HttpRequestMethodNotSupportedException.class,
        org.springframework.web.HttpMediaTypeException.class,
        org.springframework.web.servlet.NoHandlerFoundException.class,
        org.springframework.web.servlet.resource.NoResourceFoundException.class
    })
    ResponseEntity<ProblemDetail> framework(Exception e, HttpServletRequest req) {
        HttpStatus status = HttpStatus.resolve(
                ((org.springframework.web.ErrorResponse) e).getStatusCode().value());
        if (Objects.isNull(status)) status = HttpStatus.BAD_REQUEST;
        String code = switch (status) {
            case NOT_FOUND -> "NOT_FOUND";
            case METHOD_NOT_ALLOWED -> "METHOD_NOT_ALLOWED";
            case UNSUPPORTED_MEDIA_TYPE -> "UNSUPPORTED_MEDIA_TYPE";
            case NOT_ACCEPTABLE -> "NOT_ACCEPTABLE";
            default -> status.is5xxServerError() ? "INTERNAL_ERROR" : "MALFORMED_REQUEST";
        };
        return build(status, code, status.getReasonPhrase(), List.of(), req);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception e, HttpServletRequest req) {
        log.error("Unhandled error on {} {}", req.getMethod(), req.getRequestURI(), e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Internal error", List.of(), req);
    }

    static ResponseEntity<ProblemDetail> build(
            HttpStatus status, String code, String detail, List<FieldViolation> violations, HttpServletRequest req) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setType(URI.create(
                "urn:uateacher:problem:" + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        p.setTitle(status.getReasonPhrase());
        p.setInstance(URI.create(req.getRequestURI()));
        p.setProperty("code", code);
        if (!violations.isEmpty()) p.setProperty("errors", violations);
        var corr = RequestContext.correlationId();
        if (Objects.nonNull(corr)) p.setProperty("correlationId", corr.toString());
        return ResponseEntity.status(status)
                .contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
                .body(p);
    }

    private static String toCode(String beanValidationCode) {
        if (Objects.isNull(beanValidationCode)) return "INVALID";
        return switch (beanValidationCode) {
            case "NotNull", "NotBlank", "NotEmpty" -> "REQUIRED";
            case "Size", "Max", "Min" -> "OUT_OF_RANGE";
            case "Pattern" -> "BAD_FORMAT";
            default -> "INVALID";
        };
    }

    /** The most specific code of a constraint error is the last one: the constraint's simple name. */
    private static String lastCode(MessageSourceResolvable err) {
        String[] codes = err.getCodes();
        return Objects.isNull(codes) || codes.length == 0 ? null : codes[codes.length - 1];
    }

    private static String lastNode(Path path) {
        String name = null;
        for (Path.Node node : path) name = node.getName();
        return name;
    }
}
