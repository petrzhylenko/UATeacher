package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.exception;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;
import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.DocType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.common.util.TextUtils;
import ua.uateacher.integration.pdf.PdfParser;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.service.SubjectService;
import ua.uateacher.service.model.DocumentUploadRequest;

/** Checks of document uploads and document state (S-04.1). */
@Component
@RequiredArgsConstructor
public class DocumentValidator {
    static final int MAX_TITLE = 300;

    private final SubjectService subjects;
    private final DocumentVersionRepository versions;

    /** Upload metadata after validation and normalization. */
    @Builder
    public record ValidUpload(DocType type, String title, UUID subjectId, Integer gradeFrom, Integer gradeTo) {}

    public ValidUpload validateUpload(DocumentUploadRequest u) {
        DocType type = u.docType();
        throwIfInvalid(Objects.isNull(type), "docType", "REQUIRED");
        String title = Objects.requireNonNullElse(TextUtils.blankToNull(u.title()), "");
        throwIfInvalid(title.isEmpty(), "title", "REQUIRED");
        throwIfInvalid(title.length() > MAX_TITLE, "title", "TOO_LONG");
        UUID subjectId = StringUtils.hasText(u.subjectCode())
                ? subjects.requireByCode(u.subjectCode(), "subjectCode").getId()
                : null;
        if (type != DocType.OTHER) {
            throwIfInvalid(Objects.isNull(subjectId), "subjectCode", "REQUIRED");
            throwIfInvalid(Objects.isNull(u.gradeFrom()), "gradeFrom", "REQUIRED");
        }
        Integer gradeTo = Objects.nonNull(u.gradeTo()) ? u.gradeTo() : u.gradeFrom();
        throwIfInvalid(Objects.nonNull(u.gradeFrom()) && !isGrade(u.gradeFrom()), "gradeFrom", "RANGE");
        throwIfInvalid(Objects.nonNull(gradeTo) && (!isGrade(gradeTo) || gradeTo < u.gradeFrom()), "gradeTo", "RANGE");
        validateFile(u.bytes());
        return ValidUpload.builder()
                .type(type)
                .title(title)
                .subjectId(subjectId)
                .gradeFrom(u.gradeFrom())
                .gradeTo(gradeTo)
                .build();
    }

    public void validateFile(byte[] bytes) {
        throwIfInvalid(Objects.isNull(bytes) || bytes.length == 0, "file", "REQUIRED");
        throwIf(!PdfParser.looksLikePdf(bytes), ErrorCode.NOT_A_PDF);
    }

    /** The same file must not be uploaded twice in a household (T-04.1.2). */
    public void requireNotDuplicate(UUID householdId, String sha256) {
        versions.findFirstInHousehold(householdId, sha256).ifPresent(existing -> {
            throw exception(
                    ErrorCode.DUPLICATE_DOCUMENT,
                    List.of(new FieldViolation(
                            "file",
                            "DUPLICATE",
                            Map.of(
                                    "documentId", existing.getDocumentId().toString(),
                                    "documentVersionId", existing.getId().toString()))));
        });
    }

    public void requireReprocessable(DocumentVersion v) {
        throwIf(!v.getStatus().canReprocess(), ErrorCode.INVALID_STATE, "Document version", v.getStatus());
    }

    private static boolean isGrade(int g) {
        return g >= 1 && g <= 12;
    }
}
