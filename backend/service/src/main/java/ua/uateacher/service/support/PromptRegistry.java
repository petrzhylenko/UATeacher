package ua.uateacher.service.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.util.Hashes;

/**
 * Immutable, versioned prompts (ARCH-09 §4, T-05.2.3). Templates live in
 * {@code prompts/<name>/<version>.md}; {@code prompts/manifest.json} records each version's agent, purpose,
 * output schema and SHA-256. Editing a published template without a new version fails at startup and in
 * {@code PromptRegistryTest}.
 */
@Component
public class PromptRegistry {
    public record Prompt(
            String name, String version, String agent, String purpose, String schema, String sha256, String text) {
        public String id() {
            return name + "/" + version;
        }
    }

    private final Map<String, Prompt> prompts = new HashMap<>();

    public PromptRegistry() {
        JsonNode manifest = JsonMapper.shared().readTree(read("prompts/manifest.json"));
        for (var e : manifest.properties()) {
            String name = e.getKey();
            for (var v : e.getValue().properties()) {
                JsonNode meta = v.getValue();
                String text = read("prompts/" + name + "/" + v.getKey() + ".md");
                String sha = Hashes.sha256(text.getBytes(StandardCharsets.UTF_8));
                String expected = meta.path("sha256").asString();
                if (!sha.equals(expected)) {
                    throw new IllegalStateException("Prompt " + name + "/" + v.getKey()
                            + " changed without a version bump (sha256 " + sha + " != manifest " + expected + ")");
                }
                String schema = meta.hasNonNull("schema") ? meta.get("schema").asString() : null;
                prompts.put(
                        name + "/" + v.getKey(),
                        new Prompt(
                                name,
                                v.getKey(),
                                meta.path("agent").asString(),
                                meta.path("purpose").asString(),
                                schema,
                                sha,
                                text));
            }
        }
    }

    public Prompt get(String name, String version) {
        Prompt p = prompts.get(name + "/" + version);
        if (Objects.isNull(p)) throw new IllegalArgumentException("Unknown prompt " + name + "/" + version);
        return p;
    }

    public java.util.Collection<Prompt> all() {
        return prompts.values();
    }

    static String read(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing " + path, e);
        }
    }
}
