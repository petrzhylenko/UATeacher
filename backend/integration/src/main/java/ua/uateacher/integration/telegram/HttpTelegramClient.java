package ua.uateacher.integration.telegram;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bot API over the JDK HTTP client. The token is part of the URL path, so URLs and response bodies are never logged.
 */
@Slf4j
public class HttpTelegramClient implements TelegramClient {
    private static final JsonMapper JSON = JsonMapper.shared();
    private final HttpClient http;
    private final String base;

    public HttpTelegramClient(String apiUrl, String token) {
        this.http =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.base = apiUrl.replaceAll("/+$", "") + "/bot" + token + "/";
    }

    @Override
    public List<Update> getUpdates(long offset, int timeoutSeconds) {
        JsonNode result = call(
                "getUpdates",
                Map.of("offset", offset, "timeout", timeoutSeconds, "allowed_updates", List.of("message")),
                Duration.ofSeconds(timeoutSeconds + 15L));
        List<Update> out = new ArrayList<>();
        for (JsonNode u : result) {
            JsonNode m = u.path("message");
            if (m.isMissingNode()) {
                out.add(new Update(u.path("update_id").asLong(), null, null, null, null));
                continue;
            }
            out.add(new Update(
                    u.path("update_id").asLong(),
                    m.path("chat").path("id").asString(),
                    m.path("chat").path("type").asString(),
                    m.path("from").path("id").asString(null),
                    m.path("text").asString(null)));
        }
        return out;
    }

    @Override
    public void sendMessage(String chatId, String text) {
        call(
                "sendMessage",
                Map.of("chat_id", chatId, "text", text, "link_preview_options", Map.of("is_disabled", true)),
                Duration.ofSeconds(30));
    }

    private JsonNode call(String method, Map<String, ?> body, Duration timeout) {
        HttpResponse<String> response;
        try {
            response = http.send(
                    HttpRequest.newBuilder(URI.create(base + method))
                            .timeout(timeout)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new TelegramException(
                    "Telegram " + method + " failed: " + e.getClass().getSimpleName(), true, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TelegramException("Telegram " + method + " interrupted", true, null);
        }
        int status = response.statusCode();
        JsonNode json;
        try {
            json = JSON.readTree(response.body());
        } catch (RuntimeException e) {
            throw new TelegramException("Telegram " + method + ": HTTP " + status, status >= 500, null);
        }
        if (status == 200 && json.path("ok").asBoolean()) return json.path("result");
        String description = json.path("description").asString("");
        // 429 (flood control) and 5xx come back; 400 (bad chat), 401 (token), 403 (bot blocked by the user) do not
        boolean retryable = status == 429 || status >= 500;
        throw new TelegramException("Telegram " + method + ": HTTP " + status + " " + description, retryable, null);
    }
}
