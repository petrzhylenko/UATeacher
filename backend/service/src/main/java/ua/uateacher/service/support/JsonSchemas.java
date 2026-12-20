package ua.uateacher.service.support;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.exception.SchemaViolationException;

/**
 * JSON Schema (draft 2020-12) validation for jsonb payloads, events and AI outputs (E8, T-01.3.5). Schemas
 * are loaded from the classpath folder {@code contracts/}, which the build copies from the repository's
 * {@code contracts/} directory (D-24).
 */
@Component
public class JsonSchemas {
    private final SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    private final Map<String, Schema> cache = new ConcurrentHashMap<>();
    private final Map<String, String> rawCache = new ConcurrentHashMap<>();

    /** @param path relative to {@code contracts/}, e.g. {@code ai/program-outcomes.v1.schema.json} */
    public List<String> validate(String path, JsonNode instance) {
        List<Error> errors = schema(path).validate(instance);
        return errors.stream()
                .map(e -> e.getInstanceLocation() + ": " + e.getMessage())
                .toList();
    }

    public void requireValid(String path, JsonNode instance) {
        List<String> errors = validate(path, instance);
        if (!errors.isEmpty()) throw new SchemaViolationException(path, errors);
    }

    /** The schema text, e.g. to send it as a structured-output format. */
    public String raw(String path) {
        return rawCache.computeIfAbsent(path, p -> {
            try (InputStream in = new ClassPathResource("contracts/" + p).getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("Schema not found: contracts/" + p, e);
            }
        });
    }

    private Schema schema(String path) {
        return cache.computeIfAbsent(path, p -> registry.getSchema(raw(p), InputFormat.JSON));
    }
}
