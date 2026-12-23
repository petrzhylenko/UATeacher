package ua.uateacher.common.exception;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.PRECONDITION_FAILED;
import static org.springframework.http.HttpStatus.UNSUPPORTED_MEDIA_TYPE;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * Every expected failure of the API. The constant's name is the stable machine code the UI translates (D-44);
 * {@code message} is an English template for developers ({@link String#formatted}) and never gets personal data.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    // generic
    VALIDATION_FAILED(BAD_REQUEST, "Validation failed"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "%s not found"),
    STALE_VERSION(PRECONDITION_FAILED, "The resource changed; reload and retry"),
    INVALID_STATE(CONFLICT, "%s in status %s does not allow this"),

    // documents
    NOT_A_PDF(UNSUPPORTED_MEDIA_TYPE, "Only PDF files are accepted"),
    DUPLICATE_DOCUMENT(CONFLICT, "This file was already uploaded"),
    NOT_PARSED(CONFLICT, "Document version %s has no parsed pages"),

    // review
    ALREADY_APPLIED(CONFLICT, "Proposal %s was already applied"),
    PENDING_PROPOSALS(CONFLICT, "%d proposals are not decided"),

    // curriculum
    UNKNOWN_SUBJECT(BAD_REQUEST, "Unknown subject %s"),
    INVALID_GRADES(BAD_REQUEST, "Grade range %d-%d is invalid"),
    GRADE_OUT_OF_RANGE(BAD_REQUEST, "Grade %d is outside %d-%d"),
    NODE_LEVEL_ORDER(BAD_REQUEST, "A %s node cannot contain a %s node"),
    VERSION_NOT_VALID(BAD_REQUEST, "The curriculum version cannot be activated"),
    EDITION_EXISTS(CONFLICT, "An edition with this label already exists"),
    NODE_EXISTS(CONFLICT, "A node with this title already exists here"),
    NODE_NOT_EMPTY(CONFLICT, "Node %s has children or competencies"),
    COMPETENCY_CODE_EXISTS(CONFLICT, "Code %s is already used in this subject"),
    DEPENDENCY_EXISTS(CONFLICT, "This prerequisite is already linked"),
    DAG_CYCLE(CONFLICT, "The prerequisite would create a cycle"),
    CURRICULUM_VERSION_IMMUTABLE(CONFLICT, "Only DRAFT versions can be changed"),
    SHARED_CURRICULUM_READ_ONLY(HttpStatus.FORBIDDEN, "Shared catalog versions are read-only"),

    // onboarding (ARCH-11 §6.3)
    ONBOARDING_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "The household already has a student"),
    ONBOARDING_NOT_IN_PROGRESS(CONFLICT, "No onboarding run is in progress"),
    ONBOARDING_STEPS_INVALID(CONFLICT, "Some onboarding steps are not valid"),
    USERNAME_TAKEN(CONFLICT, "The username is already taken"),
    PRECONDITION_REQUIRED(HttpStatus.PRECONDITION_REQUIRED, "If-Match with the current version is required"),

    // authentication (ARCH-05 §5.1, ARCH-06 §4)
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Login required"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Wrong username or password"),
    INVALID_TOTP(HttpStatus.UNAUTHORIZED, "Wrong or reused one-time code"),
    LOGIN_CHALLENGE_EXPIRED(HttpStatus.UNAUTHORIZED, "The login step expired; start again"),
    LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "Too many failed attempts; try again later"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Not allowed"),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "Missing or invalid CSRF token"),

    // learning work (ARCH-01 §7, E-08)
    TRANSITION_NOT_ALLOWED(CONFLICT, "A task cannot move from %s to %s"),
    TRANSITION_FORBIDDEN(HttpStatus.FORBIDDEN, "%s may not move a task from %s to %s"),
    NO_ACTIVE_RUBRIC(CONFLICT, "No active rubric for this subject and task type"),
    GENERATION_FAILED(CONFLICT, "Task generation failed"),
    EVALUATION_NOT_RETRYABLE(CONFLICT, "This attempt has no failed or inconclusive evaluation to check again"),
    GATING_OVERRIDE_EXISTS(CONFLICT, "This competency is already unblocked for the student"),
    GATING_OVERRIDE_REVOKED(CONFLICT, "This override was already revoked"),

    // admin
    DIAGNOSTIC_NOTHING_TO_ASSESS(CONFLICT, "The enrollment has no active competencies to assess"),
    EXAM_VARIANT_PENDING(CONFLICT, "A new variant of this task is being prepared"),
    HINTS_NOT_ALLOWED(CONFLICT, "Hints are not available for this task"),
    HINT_LIMIT_REACHED(CONFLICT, "No more hints are available"),
    HINT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "A hint could not be prepared right now"),
    ENROLLMENT_NOT_PENDING(CONFLICT, "Only a pending enrollment can be started"),
    CURRICULUM_VERSION_NOT_ACTIVE(CONFLICT, "The curriculum version is not active for this subject and grade"),
    TELEGRAM_NOT_CONFIGURED(CONFLICT, "Telegram is not configured on this server"),
    DEAD_LETTER_RESOLVED(CONFLICT, "Dead letter %s is already resolved");

    private final HttpStatus status;
    private final String message;

    /** The machine code sent in problem responses. */
    public String code() {
        return name();
    }

    public String format(Object... args) {
        return args.length == 0 ? message : message.formatted(args);
    }
}
