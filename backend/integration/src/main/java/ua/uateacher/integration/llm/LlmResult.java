package ua.uateacher.integration.llm;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** A successful call: plain text, plus the parsed and schema-valid JSON for structured prompts. */
public record LlmResult(UUID invocationId, String text, JsonNode json, String model, boolean fallbackUsed) {}
