package ua.uateacher.service.model;

import java.util.Objects;
import java.util.UUID;
import ua.uateacher.common.domain.DocType;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.persistence.jpa.entity.Document;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;

/** A document version together with its document (household, type, subject, grades). */
public record DocumentVersionView(Document document, DocumentVersion version) {
    public UUID id() {
        return version.getId();
    }

    public UUID documentId() {
        return document.getId();
    }

    public UUID householdId() {
        return document.getHouseholdId();
    }

    public DocType docType() {
        return document.getDocType();
    }

    public DocumentVersionStatus status() {
        return version.getStatus();
    }

    public String title() {
        return document.getTitle();
    }

    public UUID subjectId() {
        return document.getSubjectId();
    }

    /** Lower grade; 1 when the document has none. */
    public int gradeFrom() {
        return Objects.requireNonNullElse(document.getGradeFrom(), 1);
    }

    /** Upper grade; equals {@link #gradeFrom()} when the document has none. */
    public int gradeTo() {
        return Objects.requireNonNullElse(document.getGradeTo(), gradeFrom());
    }

    /** The single grade of the document, or null for a range. */
    public Integer singleGrade() {
        return gradeFrom() == gradeTo() && Objects.nonNull(document.getGradeFrom()) ? gradeFrom() : null;
    }
}
