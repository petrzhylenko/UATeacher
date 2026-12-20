package ua.uateacher.service;

import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;

/**
 * The only way to call a model: prompt from the registry, provider call, invocation log, structured-output
 * validation with one identical retry (D-61). Never call it inside a database transaction.
 */
public interface AiGateway {
    LlmResult call(LlmRequest request);
}
