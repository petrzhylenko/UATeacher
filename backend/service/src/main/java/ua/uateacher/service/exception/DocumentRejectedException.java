package ua.uateacher.service.exception;

import lombok.Getter;

/** The document cannot be processed for a reason the parent must fix (unreadable, too long, nothing extracted). */
@Getter
public class DocumentRejectedException extends RuntimeException {
    private final String code;

    public DocumentRejectedException(String code, String message) {
        super(message);
        this.code = code;
    }
}
