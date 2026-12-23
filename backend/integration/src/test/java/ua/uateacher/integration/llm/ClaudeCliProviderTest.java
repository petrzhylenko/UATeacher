package ua.uateacher.integration.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import ua.uateacher.integration.config.properties.AiProperties;

/** The CLI adapter against a fake process runner: no real process and no model call (D-113). */
class ClaudeCliProviderTest {
    static final String SCHEMA = """
            {"$schema":"https://json-schema.org/draft/2020-12/schema","title":"T","type":"object",
             "properties":{"answer":{"type":"string"}},"required":["answer"]}""";

    static final String RESULT = """
            {"type":"system","subtype":"init"}
            {"type":"assistant","message":{"content":[]}}
            {"type":"result","subtype":"success","is_error":false,"result":"{\\"answer\\":\\"так\\"}",
             "structured_output":{"answer":"так"},"stop_reason":"tool_use","session_id":"s-1",
             "usage":{"input_tokens":12,"output_tokens":5,"cache_read_input_tokens":0,"cache_creation_input_tokens":900},
             "modelUsage":{"claude-sonnet-5-5":{"inputTokens":12}}}
            """.replace("\n ", " ");

    final ObjectMapper json = new ObjectMapper();

    LlmProvider.Request request(String schema) {
        return new LlmProvider.Request(
                "claude-sonnet-5-5",
                "You are a test.",
                "Клас: 4",
                List.of(ContentPart.text("Питання"), new ContentPart.Image(new byte[] {1, 2, 3}, "image/png")),
                schema,
                "low",
                800);
    }

    @Test
    void runsTheCliWithoutToolsOrSettingsAndReadsTheStructuredResult() throws Exception {
        AtomicReference<List<String>> cmd = new AtomicReference<>();
        AtomicReference<String> stdin = new AtomicReference<>();
        AtomicReference<String> system = new AtomicReference<>();
        AtomicReference<Path> dir = new AtomicReference<>();
        ProcessRunner fake = (command, workDir, in, timeout) -> {
            cmd.set(command);
            stdin.set(in);
            dir.set(workDir);
            system.set(Files.readString(Path.of(command.get(command.indexOf("--system-prompt-file") + 1))));
            assertThat(Files.list(workDir)).hasSize(1); // only the system prompt file: no CLAUDE.md
            return RESULT;
        };
        var provider = new ClaudeCliProvider(new AiProperties.ClaudeCli(null, Duration.ofSeconds(5)), fake);

        LlmProvider.Response r = provider.call(request(SCHEMA));

        assertThat(cmd.get()).startsWith("claude", "-p");
        assertThat(String.join(" ", cmd.get()))
                .contains(
                        "--tools  --no-session-persistence --strict-mcp-config --setting-sources  --model claude-sonnet-5-5")
                .contains("--effort low");
        JsonNode schema = json.readTree(cmd.get().get(cmd.get().indexOf("--json-schema") + 1));
        assertThat(schema.has("$schema")).isFalse();
        assertThat(schema.has("title")).isFalse();
        assertThat(schema.at("/properties/answer/type").asText()).isEqualTo("string");
        assertThat(system.get()).isEqualTo("You are a test.\n\nКлас: 4");

        JsonNode msg = json.readTree(stdin.get());
        assertThat(msg.path("type").asText()).isEqualTo("user");
        assertThat(msg.at("/message/content/0/text").asText()).isEqualTo("Питання");
        assertThat(msg.at("/message/content/1/source/media_type").asText()).isEqualTo("image/png");
        assertThat(msg.at("/message/content/1/source/data").asText()).isEqualTo("AQID");

        assertThat(json.readTree(r.text()).path("answer").asText()).isEqualTo("так");
        assertThat(r.stopReason()).isEqualTo("end_turn");
        assertThat(r.servedModel()).isEqualTo("claude-sonnet-5-5");
        assertThat(r.inputTokens()).isEqualTo(12L);
        assertThat(r.outputTokens()).isEqualTo(5L);
        assertThat(r.cacheWriteTokens()).isEqualTo(900L);
        assertThat(r.providerRequestId()).isEqualTo("s-1");
        assertThat(r.fallbackUsed()).isFalse();
        assertThat(Files.exists(dir.get()))
                .as("the temporary directory is removed")
                .isFalse();
    }

    @Test
    void withoutASchemaTheTextResultIsReturnedAndNoSchemaFlagIsSent() {
        AtomicReference<List<String>> cmd = new AtomicReference<>();
        var provider = new ClaudeCliProvider(new AiProperties.ClaudeCli("/opt/claude", null), (c, d, in, t) -> {
            cmd.set(c);
            return """
                    {"type":"result","subtype":"success","is_error":false,"result":"Підказка","stop_reason":"end_turn"}
                    """;
        });

        LlmProvider.Response r = provider.call(request(null));

        assertThat(cmd.get().getFirst()).isEqualTo("/opt/claude");
        assertThat(cmd.get()).doesNotContain("--json-schema");
        assertThat(r.text()).isEqualTo("Підказка");
        assertThat(r.stopReason()).isEqualTo("end_turn");
        assertThat(r.servedModel()).isEqualTo("claude-sonnet-5-5");
    }

    @Test
    void errorsKeepOnlyCodesAndSayWhetherToRetry() {
        String limit = """
                {"type":"result","subtype":"error_during_execution","is_error":true,
                 "result":"text that may echo the prompt","api_error_status":429,"terminal_reason":"api_error"}
                """.replace("\n ", " ");
        var provider = new ClaudeCliProvider(new AiProperties.ClaudeCli(null, null), (c, d, in, t) -> limit);
        assertThatThrownBy(() -> provider.call(request(null)))
                .isInstanceOf(LlmProvider.ProviderException.class)
                .hasMessage("CLI error_during_execution HTTP 429 (api_error)")
                .satisfies(e -> assertThat(((LlmProvider.ProviderException) e).retryable())
                        .isTrue());

        String bad = "{\"type\":\"result\",\"subtype\":\"error\",\"is_error\":true,\"api_error_status\":400}";
        var badRequest = new ClaudeCliProvider(new AiProperties.ClaudeCli(null, null), (c, d, in, t) -> bad);
        assertThatThrownBy(() -> badRequest.call(request(null)))
                .satisfies(e -> assertThat(((LlmProvider.ProviderException) e).retryable())
                        .isFalse());

        var silent = new ClaudeCliProvider(new AiProperties.ClaudeCli(null, null), (c, d, in, t) -> "not json\n");
        assertThatThrownBy(() -> silent.call(request(null))).hasMessage("CLI gave no result");

        var slow = new ClaudeCliProvider(new AiProperties.ClaudeCli(null, null), (c, d, in, t) -> {
            throw new TimeoutException("after 1s");
        });
        assertThatThrownBy(() -> slow.call(request(null)))
                .satisfies(e -> assertThat(((LlmProvider.ProviderException) e).timeout())
                        .isTrue());
    }

    @Test
    void theChildProcessGetsNoApiKeyAndNoClaudeCodeSession() {
        Map<String, String> env = new HashMap<>(Map.of(
                "ANTHROPIC_API_KEY", "x",
                "ANTHROPIC_AUTH_TOKEN", "x",
                "CLAUDECODE", "1",
                "CLAUDE_CODE_SESSION_ID", "x",
                "HOME", "/home/dev",
                "PATH", "/usr/bin"));
        ProcessRunner.sanitize(env);
        assertThat(env).containsOnlyKeys("HOME", "PATH");
    }
}
