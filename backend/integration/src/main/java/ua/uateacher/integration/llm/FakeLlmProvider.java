package ua.uateacher.integration.llm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Function;

/**
 * Deterministic provider for tests and offline development (ARCH-08 §4): answers with a responder function
 * chosen by the request, and records every request for assertions.
 */
public class FakeLlmProvider implements LlmProvider {
    private final List<Request> requests = Collections.synchronizedList(new ArrayList<>());
    private final ConcurrentLinkedDeque<Function<Request, Response>> queued = new ConcurrentLinkedDeque<>();
    private volatile Function<Request, Response> fallback = r -> text("{}");

    @Override
    public String name() {
        return "fake";
    }

    @Override
    public Response call(Request request) {
        requests.add(request);
        Function<Request, Response> next = queued.pollFirst();
        return (Objects.requireNonNullElse(next, fallback)).apply(request);
    }

    /** Answers the next call(s) in order, before the default responder. */
    public FakeLlmProvider enqueue(Function<Request, Response> responder) {
        queued.addLast(responder);
        return this;
    }

    public FakeLlmProvider respondWith(Function<Request, Response> responder) {
        this.fallback = responder;
        return this;
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    public void reset() {
        requests.clear();
        queued.clear();
        fallback = r -> text("{}");
    }

    public static Response text(String text) {
        return new Response(text, "end_turn", null, "fake-model", 100L, 50L, 0L, 0L, null, false);
    }

    public static Response refusal(String category) {
        return new Response("", "refusal", category, "fake-model", 100L, 0L, 0L, 0L, null, false);
    }
}
