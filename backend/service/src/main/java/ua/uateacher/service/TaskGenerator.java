package ua.uateacher.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.TaskContextPack;

/**
 * Asks the teacher agent for a task and validates it (S-08.3). Runs outside transactions: one or two model calls.
 * Every output is traced in Mongo {@code generated_exercises} (D-07).
 */
public interface TaskGenerator {
    /**
     * @param itemIds ids for the accepted items, recorded in the trace's {@code acceptedAs}
     */
    record Accepted(GeneratedTaskOutput output, List<UUID> itemIds, String traceId, List<UUID> invocationIds) {}

    /** Thrown when no valid task came out; {@code code} goes to the request's {@code error_code}. */
    class GenerationFailedException extends RuntimeException {
        private final String code;

        public GenerationFailedException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    String PROMPT = "generate-task";
    String PROMPT_VERSION = "v1";

    /** @param namesToHide the student's names, removed from material text before it reaches the model */
    default Accepted generate(TaskContextPack pack, Collection<String> namesToHide) {
        return generate(pack, namesToHide, List.of());
    }

    /**
     * @param earlierItems texts of the items of earlier variants: when set, the model writes a fresh variant of the
     *     same task (W5) and must not repeat them
     */
    Accepted generate(TaskContextPack pack, Collection<String> namesToHide, List<String> earlierItems);
}
