package ua.uateacher.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.integration.config.properties.AiProperties;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.persistence.jpa.entity.ModelInvocation;
import ua.uateacher.service.ModelInvocationService;
import ua.uateacher.service.RawOutputService;
import ua.uateacher.service.support.JsonSchemas;
import ua.uateacher.service.support.PromptRegistry;

class AiGatewayImplTest {
    final FakeLlmProvider provider = new FakeLlmProvider();
    final ModelInvocationService log = mock(ModelInvocationService.class);
    final RawOutputService raw = mock(RawOutputService.class);
    final JsonSchemas schemas = new JsonSchemas();
    final AiProperties props = new AiProperties(
            "fake",
            new AiProperties.Claude(
                    Map.of(ModelTier.PRIMARY, "m-primary", ModelTier.EXTRACTION, "m-extract"), true, null),
            null);
    final AiGatewayImpl gateway = new AiGatewayImpl(new PromptRegistry(), provider, log, raw, schemas, props);

    final RequestContext.Context ctx =
            new RequestContext.Context(Actor.system("test"), UUID.randomUUID(), UUID.randomUUID());

    @BeforeEach
    void stubs() {
        when(raw.save(any())).thenReturn("trace");
    }

    LlmRequest program() {
        return LlmRequest.builder()
                .purpose("EXTRACT_PROGRAM")
                .promptName("extract-program")
                .promptVersion("v1")
                .tier(ModelTier.EXTRACTION)
                .part(ContentPart.text("x"))
                .build();
    }

    @Test
    void validOutputIsParsedAndLogged() {
        provider.respondWith(r -> FakeLlmProvider.text("{\"outcomes\":[]}"));
        var result = call(program());
        assertThat(result.json().path("outcomes").isArray()).isTrue();
        assertThat(provider.requests().getFirst().model()).isEqualTo("m-extract");
        assertThat(provider.requests().getFirst().outputSchemaJson()).contains("\"outcomes\"");
        assertThat(provider.requests().getFirst().system()).startsWith("You extract expected learning outcomes");
        var row = ArgumentCaptor.forClass(ModelInvocation.class);
        verify(log).record(row.capture());
        assertThat(row.getValue().getStatus()).isEqualTo("OK");
        assertThat(row.getValue().getPromptVersion()).isEqualTo("extract-program/v1");
        assertThat(row.getValue().getAgent()).isEqualTo("CURRICULUM");
    }

    @Test
    void invalidOutputIsRetriedOnceWithTheIdenticalRequest() {
        provider.enqueue(r -> FakeLlmProvider.text("not json")).enqueue(r -> FakeLlmProvider.text("{\"outcomes\":[]}"));
        call(program());
        assertThat(provider.requests()).hasSize(2);
        assertThat(provider.requests().get(0)).isEqualTo(provider.requests().get(1));
        verify(log, times(2)).record(any());
    }

    @Test
    void twoInvalidOutputsFailTechnically() {
        provider.respondWith(r -> FakeLlmProvider.text("{\"wrong\":1}"));
        assertThatThrownBy(() -> call(program()))
                .isInstanceOf(AiException.class)
                .extracting(e -> ((AiException) e).reason())
                .isEqualTo(AiException.Reason.INVALID_OUTPUT);
    }

    @Test
    void refusalIsNotRetried() {
        provider.respondWith(r -> FakeLlmProvider.refusal("cyber"));
        assertThatThrownBy(() -> call(program()))
                .isInstanceOf(AiException.class)
                .extracting(e -> ((AiException) e).reason())
                .isEqualTo(AiException.Reason.REFUSED);
        assertThat(provider.requests()).hasSize(1);
    }

    @Test
    void plainTextPromptsSkipValidation() {
        provider.respondWith(r -> FakeLlmProvider.text("Текст сторінки"));
        var r = call(LlmRequest.builder()
                .promptName("transcribe-page")
                .promptVersion("v1")
                .part(ContentPart.png(new byte[] {1}))
                .build());
        assertThat(r.text()).isEqualTo("Текст сторінки");
        assertThat(r.json()).isNull();
        assertThat(provider.requests().getFirst().model()).isEqualTo("m-primary");
        verify(raw, times(0)).save(any());
    }

    /** The gateway reads the household from the request context, as in a request or a consumed message. */
    private ua.uateacher.integration.llm.LlmResult call(LlmRequest request) {
        return RequestContext.callAs(ctx, () -> gateway.call(request));
    }
}
