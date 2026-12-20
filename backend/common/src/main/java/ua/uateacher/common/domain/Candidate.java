package ua.uateacher.common.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A proposal ready to be stored: what was extracted plus our deterministic checks. */
public record Candidate(
        String type,
        int sourcePage,
        String sourceQuote,
        boolean quoteVerified,
        Double confidence,
        List<String> issues,
        Map<String, Object> payload,
        UUID modelInvocationId) {}
