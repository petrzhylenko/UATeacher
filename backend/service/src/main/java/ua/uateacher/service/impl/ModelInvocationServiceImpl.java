package ua.uateacher.service.impl;

import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.persistence.jpa.entity.ModelInvocation;
import ua.uateacher.persistence.jpa.repository.ModelInvocationRepository;
import ua.uateacher.service.ModelInvocationService;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModelInvocationServiceImpl implements ModelInvocationService {
    private final ModelInvocationRepository invocations;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(ModelInvocation i) {
        invocations.insert(i);
        log.info(
                "Model call {} {} {} attempt {}: {} in {} ms, tokens in/out {}/{}, cost {} USD",
                i.getId(),
                i.getPromptVersion(),
                Objects.requireNonNullElse(i.getServedModel(), i.getModel()),
                i.getAttempt(),
                i.getStatus(),
                i.getLatencyMs(),
                i.getInputTokens(),
                i.getOutputTokens(),
                i.getCostUsd());
    }
}
