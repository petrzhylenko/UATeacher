package ua.uateacher.integration.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import ua.uateacher.integration.config.properties.AiProperties;

/**
 * Development-only adapter that runs the local Claude Code CLI ({@code claude -p}) under the developer's own
 * subscription (D-113). It is never used by tests (they use {@link FakeLlmProvider}) and refused in the prod
 * profile: a product serving students calls the API through {@link ClaudeProvider}.
 *
 * <p>One process per call: no tools, no saved session, no setting sources, an empty working directory, and no
 * {@code ANTHROPIC_*} or Claude Code session variables in its environment, so the CLI signs in with the
 * subscription and loads no {@code CLAUDE.md}. Input and output are {@code stream-json}, which carries images;
 * the system prompt and feature context go in a temporary file. {@code maxTokens} has no CLI flag and is ignored.
 */
@Slf4j
public class ClaudeCliProvider implements LlmProvider {
    private static final ObjectMapper JSON = new ObjectMapper();

    private final AiProperties.ClaudeCli config;
    private final ProcessRunner runner;

    public ClaudeCliProvider(AiProperties.ClaudeCli config, ProcessRunner runner) {
        this.config = config;
        this.runner = runner;
    }

    @Override
    public String name() {
        return "claude-cli";
    }

    @Override
    public Response call(Request r) {
        Path dir = null;
        try {
            dir = Files.createTempDirectory("uat-claude-cli-");
            Path system = dir.resolve("system.md");
            Files.writeString(system, systemPrompt(r), StandardCharsets.UTF_8);
            Duration timeout = Objects.requireNonNullElse(config.timeout(), Duration.ofMinutes(10));
            String out = runner.run(command(r, system), dir, stdin(r), timeout);
            return parse(out, r.model());
        } catch (TimeoutException e) {
            throw new ProviderException("CLI timed out", true, true, e);
        } catch (IOException e) {
            throw new ProviderException("CLI I/O: " + e.getMessage(), false, true, e);
        } finally {
            delete(dir);
        }
    }

    List<String> command(Request r, Path systemFile) {
        List<String> cmd = new ArrayList<>(List.of(
                Objects.requireNonNullElse(config.command(), "claude"),
                "-p",
                "--input-format",
                "stream-json",
                "--output-format",
                "stream-json",
                "--verbose",
                "--tools",
                "",
                "--no-session-persistence",
                "--strict-mcp-config",
                "--setting-sources",
                "",
                "--model",
                r.model(),
                "--system-prompt-file",
                systemFile.toString()));
        if (Objects.nonNull(r.effort())) {
            cmd.add("--effort");
            cmd.add(r.effort());
        }
        if (Objects.nonNull(r.outputSchemaJson())) {
            cmd.add("--json-schema");
            cmd.add(ClaudeProvider.schemaJson(r.outputSchemaJson()));
        }
        return cmd;
    }

    static String systemPrompt(Request r) {
        if (Objects.isNull(r.featureContext()) || r.featureContext().isBlank()) return r.system();
        return r.system() + "\n\n" + r.featureContext();
    }

    /** One {@code stream-json} user message with the text and image parts in order. */
    static String stdin(Request r) {
        ArrayNode content = JSON.createArrayNode();
        for (ContentPart p : r.content()) {
            switch (p) {
                case ContentPart.Text t ->
                    content.addObject().put("type", "text").put("text", t.text());
                case ContentPart.Image img -> {
                    ObjectNode block = content.addObject().put("type", "image");
                    block.putObject("source")
                            .put("type", "base64")
                            .put("media_type", img.mediaType())
                            .put("data", Base64.getEncoder().encodeToString(img.bytes()));
                }
            }
        }
        ObjectNode msg = JSON.createObjectNode().put("type", "user");
        msg.putObject("message").put("role", "user").set("content", content);
        return msg.toString() + "\n";
    }

    /** Reads the final {@code result} event; structured output wins over the text result. */
    static Response parse(String stdout, String requestedModel) {
        JsonNode result = null;
        for (String line : stdout.split("\n")) {
            if (!line.startsWith("{")) continue;
            try {
                JsonNode n = JSON.readTree(line);
                if ("result".equals(n.path("type").asText())) result = n;
            } catch (IOException e) {
                // not an event line; ignore
            }
        }
        if (Objects.isNull(result)) throw new ProviderException("CLI gave no result", false, true, null);
        if (result.path("is_error").asBoolean(false)
                || !"success".equals(result.path("subtype").asText())) {
            int status = result.path("api_error_status").asInt(0);
            boolean retryable = status == 0 || status == 429 || status >= 500;
            // codes only: the CLI's free text may echo model output, which must not reach the log
            String reason = result.path("terminal_reason").asText("");
            throw new ProviderException(
                    "CLI " + result.path("subtype").asText("error")
                            + (status > 0 ? " HTTP " + status : "")
                            + (reason.isBlank() ? "" : " (" + reason + ")"),
                    false,
                    retryable,
                    null);
        }
        JsonNode structured = result.path("structured_output");
        String text = structured.isMissingNode() || structured.isNull()
                ? result.path("result").asText("")
                : structured.toString();
        String stop = structured.isMissingNode() || structured.isNull()
                ? result.path("stop_reason").asText(null)
                : "end_turn";
        JsonNode usage = result.path("usage");
        String served = requestedModel;
        Iterator<Map.Entry<String, JsonNode>> models =
                result.path("modelUsage").properties().iterator();
        if (models.hasNext()) served = models.next().getKey();
        return new Response(
                text,
                stop,
                null,
                served,
                longOrNull(usage, "input_tokens"),
                longOrNull(usage, "output_tokens"),
                longOrNull(usage, "cache_read_input_tokens"),
                longOrNull(usage, "cache_creation_input_tokens"),
                result.path("session_id").asText(null),
                !served.equals(requestedModel));
    }

    private static Long longOrNull(JsonNode n, String field) {
        return n.hasNonNull(field) ? n.get(field).asLong() : null;
    }

    private static void delete(Path dir) {
        if (Objects.isNull(dir)) return;
        try (var files = Files.walk(dir)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.debug("Could not delete {}", p);
                }
            });
        } catch (IOException e) {
            log.debug("Could not clean {}", dir);
        }
    }
}
