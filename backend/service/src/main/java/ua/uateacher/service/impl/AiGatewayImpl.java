package ua.uateacher.service.impl;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.integration.config.properties.AiProperties;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmProvider;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.llm.Pricing;
import ua.uateacher.persistence.jpa.entity.ModelInvocation;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.ModelInvocationService;
import ua.uateacher.service.RawOutputService;
import ua.uateacher.service.model.RawOutput;
import ua.uateacher.service.support.JsonSchemas;
import ua.uateacher.service.support.PromptRegistry;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiGatewayImpl implements AiGateway {
    private static final int MAX_ATTEMPTS = 2;
    private static final JsonMapper JSON = JsonMapper.shared();

    private final PromptRegistry registry;
    private final LlmProvider provider;
    private final ModelInvocationService invocations;
    private final RawOutputService rawOutputs;
    private final JsonSchemas schemas;
    private final AiProperties props;

    /** One attempt's context, for the invocation log. */
    private record Attempt(
            UUID id,
            UUID householdId,
            LlmRequest request,
            PromptRegistry.Prompt prompt,
            String model,
            Effort effort,
            int number,
            long startedNanos) {}

    @Override
    public LlmResult call(LlmRequest req) {
        PromptRegistry.Prompt prompt = registry.get(req.promptName(), req.promptVersion());
        String model = props.claude().model(Objects.requireNonNullElse(req.tier(), ModelTier.PRIMARY));
        String schemaJson = Objects.isNull(prompt.schema()) ? null : schemas.raw(prompt.schema());
        Effort effort = Objects.requireNonNullElse(req.effort(), Effort.HIGH);
        var providerRequest = new LlmProvider.Request(
                model,
                prompt.text(),
                req.featureContext(),
                req.content(),
                schemaJson,
                effort.name().toLowerCase(Locale.ROOT),
                Objects.requireNonNullElse(req.maxTokens(), 16000));
        UUID householdId = RequestContext.householdId();
        log.debug(
                "Model call {} via {} ({}, effort {}, {} content parts) for {}:{}",
                prompt.id(),
                provider.name(),
                model,
                effort,
                req.content().size(),
                req.relatedEntityType(),
                req.relatedEntityId());

        AiException last = null;
        for (int n = 1; n <= MAX_ATTEMPTS; n++) {
            var attempt = new Attempt(Ids.next(), householdId, req, prompt, model, effort, n, System.nanoTime());
            LlmProvider.Response res;
            try {
                res = provider.call(providerRequest);
            } catch (LlmProvider.ProviderException e) {
                log(attempt, null, e.timeout() ? "TIMEOUT" : "ERROR", null);
                log.warn("Model call {} attempt {} failed: {}", prompt.id(), n, e.getMessage());
                throw new AiException(
                        e.retryable() ? AiException.Reason.UNAVAILABLE : AiException.Reason.ERROR,
                        "Model call failed: " + e.getMessage(),
                        attempt.id(),
                        e);
            }
            if ("refusal".equals(res.stopReason())) {
                log(attempt, res, "REFUSED", null);
                log.warn("Model declined {} ({})", prompt.id(), res.refusalCategory());
                throw new AiException(
                        AiException.Reason.REFUSED,
                        "Model declined (" + res.refusalCategory() + ")",
                        attempt.id(),
                        null);
            }
            if (Objects.isNull(schemaJson)) {
                log(attempt, res, "OK", null);
                return new LlmResult(attempt.id(), res.text(), null, res.servedModel(), res.fallbackUsed());
            }
            JsonNode json = null;
            List<String> violations;
            if ("max_tokens".equals(res.stopReason())) {
                violations = List.of("output truncated at max_tokens");
            } else {
                try {
                    json = JSON.readTree(Objects.requireNonNullElse(res.text(), ""));
                    violations = schemas.validate(prompt.schema(), json);
                } catch (JacksonException e) {
                    violations = List.of("not valid JSON: " + e.getOriginalMessage());
                }
            }
            boolean ok = violations.isEmpty();
            String trace = rawOutputs.save(RawOutput.builder()
                    .householdId(householdId)
                    .kind(req.purpose())
                    .ownerType(req.relatedEntityType())
                    .ownerId(req.relatedEntityId())
                    .promptVersion(prompt.id())
                    .invocationId(attempt.id())
                    .rawOutput(res.text())
                    .accepted(ok)
                    .violations(violations)
                    .build());
            log(attempt, res, ok ? "OK" : "INVALID_OUTPUT", trace);
            if (ok) return new LlmResult(attempt.id(), res.text(), json, res.servedModel(), res.fallbackUsed());
            log.warn(
                    "Invalid output from {} (attempt {}/{}, trace {}): {}",
                    prompt.id(),
                    n,
                    MAX_ATTEMPTS,
                    trace,
                    violations);
            last = new AiException(
                    AiException.Reason.INVALID_OUTPUT, "Invalid model output: " + violations, attempt.id(), null);
        }
        throw last;
    }

    private void log(Attempt a, LlmProvider.Response res, String status, String traceRef) {
        var b = ModelInvocation.builder()
                .id(a.id())
                .householdId(a.householdId())
                .agent(
                        Objects.nonNull(a.request().agent())
                                ? a.request().agent().name()
                                : a.prompt().agent())
                .purpose(
                        Objects.nonNull(a.request().purpose())
                                ? a.request().purpose()
                                : a.prompt().purpose())
                .provider(provider.name())
                .model(a.model())
                .promptVersion(a.prompt().id())
                .promptHash(a.prompt().sha256())
                .schemaVersion(a.prompt().schema())
                .effort(a.effort().name().toLowerCase(Locale.ROOT))
                .attempt(a.number())
                .latencyMs((int) ((System.nanoTime() - a.startedNanos()) / 1_000_000))
                .status(status)
                .relatedEntityType(a.request().relatedEntityType())
                .relatedEntityId(a.request().relatedEntityId())
                .traceRef(traceRef);
        if (Objects.nonNull(res)) {
            b.servedModel(res.servedModel())
                    .inputTokens(toInt(res.inputTokens()))
                    .outputTokens(toInt(res.outputTokens()))
                    .cacheReadTokens(toInt(res.cacheReadTokens()))
                    .cacheWriteTokens(toInt(res.cacheWriteTokens()))
                    .costUsd(Pricing.cost(
                            res.servedModel(),
                            res.inputTokens(),
                            res.outputTokens(),
                            res.cacheReadTokens(),
                            res.cacheWriteTokens()))
                    .stopReason(res.stopReason())
                    .refusalCategory(res.refusalCategory())
                    .providerRequestId(res.providerRequestId());
        }
        try {
            invocations.record(b.build());
        } catch (RuntimeException e) {
            log.error("Could not write model invocation {}", a.id(), e);
        }
    }

    private static Integer toInt(Long v) {
        return Objects.isNull(v) ? null : Math.toIntExact(v);
    }
}
