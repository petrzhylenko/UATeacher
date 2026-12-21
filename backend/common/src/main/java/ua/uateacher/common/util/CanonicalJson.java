package ua.uateacher.common.util;

import lombok.experimental.UtilityClass;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Deterministic JSON text (sorted keys) for hashing. */
@UtilityClass
public class CanonicalJson {
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    public static String of(Object value) {
        JsonNode node = MAPPER.valueToTree(value);
        return MAPPER.writeValueAsString(sort(node));
    }

    private static JsonNode sort(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = MAPPER.createObjectNode();
            node.propertyNames().stream().sorted().forEach(k -> sorted.set(k, sort(node.get(k))));
            return sorted;
        }
        if (node.isArray()) {
            var arr = MAPPER.createArrayNode();
            node.forEach(n -> arr.add(sort(n)));
            return arr;
        }
        return node;
    }

    public static JsonMapper mapper() {
        return MAPPER;
    }
}
