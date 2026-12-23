package ua.uateacher.integration.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.UnexpectedStatusCodeException;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** UATCHR-0047: an API error says what went wrong, not only "HTTP 400". */
class ClaudeProviderErrorTest {
    @Test
    void anApiErrorNamesItsTypeMessageAndRequest() {
        var e = BadRequestException.builder()
                .headers(Headers.builder().put("request-id", "req_011demo").build())
                .body(JsonValue.from(Map.of(
                        "type",
                        "error",
                        "error",
                        Map.of(
                                "type",
                                "invalid_request_error",
                                "message",
                                "Your credit balance is too low\n to access the Anthropic API."))))
                .build();
        assertThat(ClaudeProvider.describe(e))
                .isEqualTo("HTTP 400 invalid_request_error: Your credit balance is too low to access the Anthropic API."
                        + " (request req_011demo)");
    }

    @Test
    void aBareStatusStaysShortAndALongMessageIsCut() {
        var bare = UnexpectedStatusCodeException.builder()
                .statusCode(503)
                .headers(Headers.builder().build())
                .body(JsonValue.from(Map.of()))
                .build();
        assertThat(ClaudeProvider.describe(bare)).isEqualTo("HTTP 503");

        var longer = BadRequestException.builder()
                .headers(Headers.builder().build())
                .body(JsonValue.from(Map.of(
                        "type", "error", "error", Map.of("type", "invalid_request_error", "message", "x".repeat(400)))))
                .build();
        assertThat(ClaudeProvider.describe(longer))
                .endsWith("x…")
                .hasSize("HTTP 400 invalid_request_error: ".length() + 301);
    }
}
