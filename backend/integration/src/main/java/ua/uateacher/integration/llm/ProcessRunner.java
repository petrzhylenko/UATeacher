package ua.uateacher.integration.llm;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Runs one external command with stdin and returns its stdout; a seam so tests never start a real process. */
@FunctionalInterface
public interface ProcessRunner {
    String run(List<String> command, Path workDir, String stdin, Duration timeout) throws IOException, TimeoutException;

    /**
     * The real runner. The child gets the backend's environment minus Anthropic credentials and Claude Code session
     * variables, so the CLI signs in with the developer's subscription rather than an API key from {@code .env}.
     */
    static ProcessRunner system() {
        return (command, workDir, stdin, timeout) -> {
            ProcessBuilder pb = new ProcessBuilder(command).directory(workDir.toFile());
            sanitize(pb.environment());
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process p = pb.start();
            CompletableFuture<byte[]> out = CompletableFuture.supplyAsync(() -> {
                try {
                    return p.getInputStream().readAllBytes();
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            try (var in = p.getOutputStream()) {
                in.write(stdin.getBytes(StandardCharsets.UTF_8));
            }
            try {
                if (!p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    p.destroyForcibly();
                    throw new TimeoutException("after " + timeout);
                }
                return new String(out.get(), StandardCharsets.UTF_8);
            } catch (InterruptedException e) {
                p.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            } catch (java.util.concurrent.ExecutionException e) {
                throw new IOException("could not read output", e.getCause());
            }
        };
    }

    static void sanitize(Map<String, String> env) {
        env.keySet()
                .removeIf(k -> k.startsWith("ANTHROPIC_")
                        || k.equals("CLAUDECODE")
                        || k.startsWith("CLAUDE_CODE_")
                        || k.equals("CLAUDE_PID")
                        || k.equals("CLAUDE_EFFORT"));
    }
}
