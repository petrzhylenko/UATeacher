package ua.uateacher.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import ua.uateacher.service.model.GeneratedTaskOutput;
import ua.uateacher.service.model.TaskContextPack;

/**
 * Asks the assessment agent for one diagnostic question (T-07.6.2), key-checked only, and validates it. Runs outside
 * transactions; every output is traced in Mongo {@code generated_exercises} (D-07). Failures throw {@link
 * TaskGenerator.GenerationFailedException} with the same codes as task generation.
 */
public interface DiagnosticItemGenerator {
    String PROMPT = "generate-diagnostic-item";
    String PROMPT_VERSION = "v1";

    /**
     * @param materials lessons linked to the competency, for level and wording only
     * @param previous items already asked about this competency in the session, as the student saw them
     * @param namesToHide the student's names, removed from material text
     */
    record Request(
            UUID competencyId,
            String competencyCode,
            String statement,
            String subjectName,
            int grade,
            int difficulty,
            List<TaskContextPack.Material> materials,
            List<Asked> previous,
            Collection<String> namesToHide) {}

    /** An item already asked: its text and options, never its answer key. */
    record Asked(String text, List<String> options) {}

    record Accepted(GeneratedTaskOutput.Item item, String traceId, List<UUID> invocationIds) {}

    /** @param itemId the id the accepted item will be stored under (recorded in the trace) */
    Accepted generate(Request request, UUID itemId);
}
