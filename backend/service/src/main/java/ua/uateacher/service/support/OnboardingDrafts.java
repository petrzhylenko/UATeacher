package ua.uateacher.service.support;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import ua.uateacher.common.domain.OnboardingStep;
import ua.uateacher.common.domain.OnboardingStepStatus;
import ua.uateacher.common.exception.FieldViolation;

/**
 * The step drafts of an onboarding run as stored in {@code profile.onboarding_run.steps} (ARCH-11 §5.1):
 * {@code {STEP: {status, data, errors, savedAt, savedByParentId}}}. CREDENTIALS data is {@link StoredCredentials}.
 */
@UtilityClass
public class OnboardingDrafts {
    private static final JsonMapper JSON = JsonMapper.shared();

    /** The login draft: the password exists only as its Argon2id hash (D-75). */
    public record StoredCredentials(String username, String passwordHash) {}

    public record Draft(OnboardingStepStatus status, JsonNode data, List<FieldViolation> errors, Instant savedAt) {
        public static final Draft NOT_STARTED = new Draft(OnboardingStepStatus.NOT_STARTED, null, List.of(), null);

        public boolean saved() {
            return Objects.nonNull(data);
        }
    }

    public static ObjectNode empty() {
        return JSON.createObjectNode();
    }

    public static Draft get(JsonNode steps, OnboardingStep step) {
        JsonNode node = Objects.isNull(steps) ? null : steps.get(step.name());
        if (Objects.isNull(node) || node.isNull()) return Draft.NOT_STARTED;
        JsonNode savedAt = node.get("savedAt");
        return new Draft(
                OnboardingStepStatus.valueOf(node.get("status").asString()),
                node.get("data"),
                node.has("errors") ? List.of(JSON.treeToValue(node.get("errors"), FieldViolation[].class)) : List.of(),
                Objects.isNull(savedAt) || savedAt.isNull() ? null : Instant.parse(savedAt.asString()));
    }

    /** The draft's data as the given type, or null if the step was never saved. */
    public static <T> T data(JsonNode steps, OnboardingStep step, Class<T> type) {
        Draft d = get(steps, step);
        return d.saved() ? JSON.treeToValue(d.data(), type) : null;
    }

    /** A copy of {@code steps} with the step's draft replaced. */
    public static ObjectNode put(
            JsonNode steps,
            OnboardingStep step,
            Object data,
            List<FieldViolation> errors,
            Instant savedAt,
            UUID parentId) {
        ObjectNode copy = Objects.isNull(steps) ? empty() : (ObjectNode) steps.deepCopy();
        ObjectNode node = copy.putObject(step.name());
        node.put("status", (errors.isEmpty() ? OnboardingStepStatus.VALID : OnboardingStepStatus.INVALID).name());
        node.set("data", JSON.valueToTree(data));
        node.set("errors", JSON.valueToTree(errors));
        node.put("savedAt", savedAt.toString());
        node.put("savedByParentId", parentId.toString());
        return copy;
    }

    /** A copy of {@code steps} with a saved step's status and errors replaced after re-validation. */
    public static ObjectNode revalidated(JsonNode steps, OnboardingStep step, List<FieldViolation> errors) {
        ObjectNode copy = (ObjectNode) steps.deepCopy();
        ObjectNode node = (ObjectNode) copy.get(step.name());
        node.put("status", (errors.isEmpty() ? OnboardingStepStatus.VALID : OnboardingStepStatus.INVALID).name());
        node.set("errors", JSON.valueToTree(errors));
        return copy;
    }
}
