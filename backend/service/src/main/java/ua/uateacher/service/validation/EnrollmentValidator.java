package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;

import java.util.Objects;
import org.springframework.stereotype.Component;
import ua.uateacher.contract.model.StartEnrollmentRequest;

/** Starting a pending enrollment needs the curriculum version the parent chose. */
@Component
public class EnrollmentValidator {
    public void validateStart(StartEnrollmentRequest r) {
        throwIfInvalid(Objects.isNull(r) || Objects.isNull(r.curriculumVersionId()), "curriculumVersionId", "REQUIRED");
    }
}
