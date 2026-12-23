package ua.uateacher.integration.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaImageBlockParam;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import ua.uateacher.integration.config.properties.AiProperties;

/**
 * Claude adapter on the official Anthropic Java SDK (D-68 as amended by D-81): structured output through
 * {@code output_config.format}, effort, a cached system prompt and feature context, image input, the refusal
 * stop reason and server-side fallbacks. The client resolves credentials from the environment
 * ({@code ANTHROPIC_API_KEY} or an {@code ant auth login} profile).
 */
public class ClaudeProvider implements LlmProvider {
    private static final ObjectMapper SCHEMA_MAPPER = new ObjectMapper();

    private final AiProperties.Claude config;
    private volatile AnthropicClient client;

    public ClaudeProvider(AiProperties.Claude config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "anthropic";
    }

    private AnthropicClient client() {
        if (Objects.isNull(client)) {
            synchronized (this) {
                if (Objects.isNull(client)) {
                    client = AnthropicOkHttpClient.builder()
                            .fromEnv()
                            .timeout(Objects.requireNonNullElse(config.timeout(), Duration.ofMinutes(10)))
                            .build();
                }
            }
        }
        return client;
    }

    MessageCreateParams buildParams(Request r) {
        BetaCacheControlEphemeral cache = BetaCacheControlEphemeral.builder().build();
        List<BetaTextBlockParam> system = new ArrayList<>();
        system.add(BetaTextBlockParam.builder()
                .text(r.system())
                .cacheControl(cache)
                .build());
        if (Objects.nonNull(r.featureContext()) && !r.featureContext().isBlank()) {
            system.add(BetaTextBlockParam.builder()
                    .text(r.featureContext())
                    .cacheControl(cache)
                    .build());
        }
        List<BetaContentBlockParam> parts = new ArrayList<>();
        for (ContentPart p : r.content()) {
            switch (p) {
                case ContentPart.Text t ->
                    parts.add(BetaContentBlockParam.ofText(
                            BetaTextBlockParam.builder().text(t.text()).build()));
                case ContentPart.Image img ->
                    parts.add(BetaContentBlockParam.ofImage(BetaImageBlockParam.builder()
                            .source(BetaBase64ImageSource.builder()
                                    .data(Base64.getEncoder().encodeToString(img.bytes()))
                                    .mediaType(BetaBase64ImageSource.MediaType.of(img.mediaType()))
                                    .build())
                            .build()));
            }
        }
        BetaOutputConfig.Builder output = BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(r.effort()));
        if (Objects.nonNull(r.outputSchemaJson())) {
            output.format(BetaJsonOutputFormat.builder()
                    .schema(schema(r.outputSchemaJson()))
                    .build());
        }
        MessageCreateParams.Builder b = MessageCreateParams.builder()
                .model(r.model())
                .maxTokens(r.maxTokens())
                .systemOfBetaTextBlockParams(system)
                .outputConfig(output.build())
                .addUserMessageOfContentBlockParams(parts);
        if (!Boolean.FALSE.equals(config.fallbacks())) {
            b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return b.build();
    }

    /**
     * What the API said, for the log (D-121): status, error type and code, the API's own message and the request id to
     * quote to support. The message is the API's text about the request (for example "credit balance is too low",
     * "prompt is too long"), never request or model content; it is cut to one line of at most 300 characters.
     */
    static String describe(AnthropicServiceException e) {
        StringBuilder sb = new StringBuilder("HTTP ").append(e.statusCode());
        e.type().ifPresent(t -> sb.append(' ').append(t.asString()));
        e.errorCode().ifPresent(c -> sb.append(" [").append(c).append(']'));
        e.apiMessage()
                .map(m -> m.replaceAll("\\s+", " ").strip())
                .filter(m -> !m.isEmpty())
                .ifPresent(m -> sb.append(": ").append(m.length() > 300 ? m.substring(0, 300) + "…" : m));
        e.requestId().ifPresent(id -> sb.append(" (request ").append(id).append(')'));
        return sb.toString();
    }

    @Override
    public Response call(Request r) {
        BetaMessage msg;
        try {
            msg = client().beta().messages().create(buildParams(r));
        } catch (RateLimitException e) {
            throw new ProviderException("rate limited", false, true, e);
        } catch (AnthropicServiceException e) {
            boolean retryable = e.statusCode() >= 500 || e.statusCode() == 429 || e.statusCode() == 529;
            throw new ProviderException(describe(e), false, retryable, e);
        } catch (AnthropicIoException e) {
            boolean timeout = e.getCause() instanceof java.io.InterruptedIOException;
            throw new ProviderException("I/O: " + e.getMessage(), timeout, true, e);
        }
        String text = msg.content().stream()
                .flatMap(c -> c.text().stream())
                .map(t -> t.text())
                .collect(Collectors.joining());
        String stop = msg.stopReason().map(s -> s.asString()).orElse(null);
        String refusalCategory = msg.stopDetails()
                .flatMap(d -> d.category())
                .map(Object::toString)
                .orElse(null);
        var usage = msg.usage();
        String served = msg.model().asString();
        return new Response(
                text,
                stop,
                refusalCategory,
                served,
                usage.inputTokens(),
                usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(null),
                usage.cacheCreationInputTokens().orElse(null),
                null,
                !served.equals(r.model()));
    }

    /** Our contract schemas minus the meta keywords the structured-output format does not need. */
    static BetaJsonOutputFormat.Schema schema(String json) {
        var b = BetaJsonOutputFormat.Schema.builder();
        schemaMap(json).forEach((k, v) -> b.putAdditionalProperty(k, JsonValue.from(v)));
        return b.build();
    }

    /** The same cleaned schema as JSON text, for the CLI's {@code --json-schema}. */
    static String schemaJson(String json) {
        try {
            return SCHEMA_MAPPER.writeValueAsString(schemaMap(json));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Bad output schema", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schemaMap(String json) {
        try {
            Map<String, Object> map = new LinkedHashMap<>(SCHEMA_MAPPER.readValue(json, Map.class));
            map.remove("$schema");
            map.remove("$id");
            map.remove("title");
            map.remove("description");
            return map;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Bad output schema", e);
        }
    }
}
