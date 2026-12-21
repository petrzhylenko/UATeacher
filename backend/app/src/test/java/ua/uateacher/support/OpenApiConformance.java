package ua.uateacher.support;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * API-first guard (D-99): every response the integration tests receive from {@code /api/parent} or
 * {@code /api/student} must be declared in its contract ({@code contracts/openapi/*-api.yaml}) for its path, method and status, and its JSON body must match the
 * declared schema. A failure names the operation and the schema errors.
 */
@TestConfiguration(proxyBeanMethods = false)
public class OpenApiConformance {
    static final File PARENT_SPEC = new File("../../contracts/openapi/parent-api.yaml");
    static final File STUDENT_SPEC = new File("../../contracts/openapi/student-api.yaml");

    @Bean
    MockMvcBuilderCustomizer openApiConformanceCheck() {
        Checker parent = new Checker("/api/parent", PARENT_SPEC);
        Checker student = new Checker("/api/student", STUDENT_SPEC);
        return builder -> builder.alwaysDo(parent).alwaysDo(student);
    }

    static final class Checker implements ResultHandler {
        private record Route(Pattern pattern, JsonNode item) {}

        private final String base;
        private final List<Route> routes = new ArrayList<>();
        private final JsonNode sharedResponses;
        private final ObjectNode schemaDocument;
        private final SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
        private final Map<String, Schema> schemas = new ConcurrentHashMap<>();

        Checker(String base, File spec) {
            this.base = base;
            JsonNode root = YAMLMapper.shared().readTree(spec);
            sharedResponses = root.path("components").path("responses");
            root.path("paths")
                    .properties()
                    .forEach(e -> routes.add(new Route(
                            Pattern.compile(base + e.getKey().replaceAll("\\{[^/]+}", "[^/]+")), e.getValue())));
            // components.schemas as one JSON Schema document: #/components/schemas/X → #/$defs/X
            String defs =
                    root.path("components").path("schemas").toString().replace("#/components/schemas/", "#/$defs/");
            schemaDocument = JsonMapper.shared().createObjectNode();
            schemaDocument.put("$schema", "https://json-schema.org/draft/2020-12/schema");
            schemaDocument.set("$defs", JsonMapper.shared().readTree(defs));
        }

        @Override
        public void handle(MvcResult result) throws Exception {
            String path = result.getRequest().getRequestURI();
            if (!path.startsWith(base + "/") || path.startsWith(base + "/mcp")) return;
            String method = result.getRequest().getMethod().toLowerCase();
            int status = result.getResponse().getStatus();
            String where = result.getRequest().getMethod() + " " + path + " → " + status;
            JsonNode operation = routes.stream()
                    .filter(r -> r.pattern().matcher(path).matches())
                    .map(r -> r.item().path(method))
                    .filter(op -> !op.isMissingNode())
                    .findFirst()
                    .orElse(null);
            if (Objects.isNull(operation)) {
                if (status == 404 || status == 405) return; // unknown routes are part of the error tests
                throw new AssertionError("Not in the OpenAPI contract: " + where);
            }
            JsonNode response = operation.path("responses").path(String.valueOf(status));
            boolean declared = !response.isMissingNode();
            if (!declared) response = operation.path("responses").path("default");
            if (!declared && status < 400)
                throw new AssertionError("Undocumented success status for "
                        + operation.path("operationId").asString() + ": " + where);
            String ref = schemaRef(response);
            String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            if (Objects.isNull(ref) || body.isEmpty()) return;
            List<Error> errors = schema(ref).validate(JsonMapper.shared().readTree(body));
            if (!errors.isEmpty())
                throw new AssertionError(
                        "Response of " + operation.path("operationId").asString() + " (" + where
                                + ") does not match " + ref + ": "
                                + errors.stream()
                                        .map(e -> e.getInstanceLocation() + " " + e.getMessage())
                                        .toList());
        }

        /** The response's JSON body schema (shared responses resolved), with refs pointing into the document. */
        private String schemaRef(JsonNode response) {
            if (response.has("$ref"))
                response = sharedResponses.path(
                        response.path("$ref").asString().substring("#/components/responses/".length()));
            JsonNode content = response.path("content");
            JsonNode schema = content.path("application/json").path("schema");
            if (schema.isMissingNode())
                schema = content.path("application/problem+json").path("schema");
            if (schema.isMissingNode()) return null;
            return schema.toString().replace("#/components/schemas/", "#/$defs/");
        }

        private Schema schema(String inlineSchema) {
            return schemas.computeIfAbsent(inlineSchema, s -> {
                ObjectNode doc = schemaDocument.deepCopy();
                JsonMapper.shared().readTree(s).properties().forEach(e -> doc.set(e.getKey(), e.getValue()));
                return registry.getSchema(doc);
            });
        }
    }
}
