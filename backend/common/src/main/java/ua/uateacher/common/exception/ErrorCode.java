package ua.uateacher.common.exception;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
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
    RESOURCE_NOT_FOUND(NOT_FOUND, "%s not found"),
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
    SHARED_CURRICULUM_READ_ONLY(FORBIDDEN, "Shared catalog versions are read-only"),

    // admin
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
