package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;

import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import ua.uateacher.contract.model.GatingOverrideRequest;

/** A gating override needs a reason (audited) and, when it ends, an end in the future. */
@Component
public class GatingOverrideValidator {
    public static final int MAX_REASON = 500;

    public void validate(GatingOverrideRequest r, Instant now) {
        throwIfInvalid(Objects.isNull(r.competencyId()), "competencyId", "REQUIRED");
        throwIfInvalid(!StringUtils.hasText(r.reason()), "reason", "REQUIRED");
        throwIfInvalid(r.reason().strip().length() > MAX_REASON, "reason", "TOO_LONG");
        throwIfInvalid(Objects.nonNull(r.validTo()) && !r.validTo().isAfter(now), "validTo", "NOT_IN_FUTURE");
    }
}
