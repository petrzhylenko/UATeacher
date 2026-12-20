package ua.uateacher.app.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ua.uateacher.ai.api.AiException;
import ua.uateacher.ai.api.ContentPart;
import ua.uateacher.ai.api.LlmRequest;
import ua.uateacher.ai.api.ModelTier;
import ua.uateacher.ai.infrastructure.FakeLlmProvider;
import ua.uateacher.platform.actor.Actor;
import ua.uateacher.platform.actor.RequestContext;
import ua.uateacher.platform.json.JsonSchemas;

class DefaultAiGatewayTest {
    final FakeLlmProvider provider = new FakeLlmProvider();
    final InvocationLog log = mock(InvocationLog.class);
    final RawOutputStore raw = mock(RawOutputStore.class);
    final JsonSchemas schemas = new JsonSchemas();
    final AiProps props = new AiProps(
            "fake",
            new AiProps.Claude(Map.of(ModelTier.PRIMARY, "m-primary", ModelTier.EXTRACTION, "m-extract"), true, null));
    final DefaultAiGateway gateway = new DefaultAiGateway(new PromptRegistry(), provider, log, raw, schemas, props);

    @BeforeEach
    void context() {
        RequestContext.set(new RequestContext.Context(Actor.system("test"), UUID.randomUUID(), UUID.randomUUID()));
        when(raw.save(any(), anyString(), any(), any(), anyString(), any(), any(), anyBoolean(), anyList()))
                .thenReturn("trace");
    }

    @AfterEach
    void clear() {
        RequestContext.clear();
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
        var result = gateway.call(program());
        assertThat(result.json().path("outcomes").isArray()).isTrue();
        assertThat(provider.requests().getFirst().model()).isEqualTo("m-extract");
        assertThat(provider.requests().getFirst().outputSchemaJson()).contains("\"outcomes\"");
        assertThat(provider.requests().getFirst().system()).startsWith("You extract expected learning outcomes");
        var row = ArgumentCaptor.forClass(InvocationLog.Row.class);
        verify(log).write(row.capture());
        assertThat(row.getValue().status()).isEqualTo("OK");
        assertThat(row.getValue().promptVersion()).isEqualTo("extract-program/v1");
        assertThat(row.getValue().agent()).isEqualTo("CURRICULUM");
    }

    @Test
    void invalidOutputIsRetriedOnceWithTheIdenticalRequest() {
        provider.enqueue(r -> FakeLlmProvider.text("not json")).enqueue(r -> FakeLlmProvider.text("{\"outcomes\":[]}"));
        gateway.call(program());
        assertThat(provider.requests()).hasSize(2);
        assertThat(provider.requests().get(0)).isEqualTo(provider.requests().get(1));
        verify(log, times(2)).write(any());
    }

    @Test
    void twoInvalidOutputsFailTechnically() {
        provider.respondWith(r -> FakeLlmProvider.text("{\"wrong\":1}"));
        assertThatThrownBy(() -> gateway.call(program()))
                .isInstanceOf(AiException.class)
                .extracting(e -> ((AiException) e).reason())
                .isEqualTo(AiException.Reason.INVALID_OUTPUT);
    }

    @Test
    void refusalIsNotRetried() {
        provider.respondWith(r -> FakeLlmProvider.refusal("cyber"));
        assertThatThrownBy(() -> gateway.call(program()))
                .isInstanceOf(AiException.class)
                .extracting(e -> ((AiException) e).reason())
                .isEqualTo(AiException.Reason.REFUSED);
        assertThat(provider.requests()).hasSize(1);
    }

    @Test
    void plainTextPromptsSkipValidation() {
        provider.respondWith(r -> FakeLlmProvider.text("Текст сторінки"));
        var r = gateway.call(LlmRequest.builder()
                .promptName("transcribe-page")
                .promptVersion("v1")
                .part(ContentPart.png(new byte[] {1}))
                .build());
        assertThat(r.text()).isEqualTo("Текст сторінки");
        assertThat(r.json()).isNull();
        assertThat(provider.requests().getFirst().model()).isEqualTo("m-primary");
        verify(raw, times(0))
                .save(any(), anyString(), any(), any(), anyString(), any(), any(), anyBoolean(), anyList());
        assertThat(List.of()).isEmpty();
    }
}
