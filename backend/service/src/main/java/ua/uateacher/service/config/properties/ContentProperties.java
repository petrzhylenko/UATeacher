package ua.uateacher.service.config.properties;

import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code uat.content}: parsing and extraction limits. */
@ConfigurationProperties("uat.content")
public record ContentProperties(
        Integer maxPages,
        Integer renderDpi,
        Integer programPagesPerCall,
        Integer textbookPagesPerCall,
        Boolean visionFallback,
        Integer minTextCharsPerPage,
        Integer workers) {
    public int maxPagesOr() {
        return Objects.requireNonNullElse(maxPages, 400);
    }

    public int dpi() {
        return Objects.requireNonNullElse(renderDpi, 150);
    }

    public int programChunk() {
        return Objects.requireNonNullElse(programPagesPerCall, 3);
    }

    public int textbookChunk() {
        return Objects.requireNonNullElse(textbookPagesPerCall, 4);
    }

    public boolean vision() {
        return Objects.isNull(visionFallback) || visionFallback;
    }

    public int minChars() {
        return Objects.requireNonNullElse(minTextCharsPerPage, 80);
    }

    public int workerCount() {
        return Objects.requireNonNullElse(workers, 2);
    }
}
