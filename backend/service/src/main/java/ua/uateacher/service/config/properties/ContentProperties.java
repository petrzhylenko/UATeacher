package ua.uateacher.service.config.properties;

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
        return maxPages == null ? 400 : maxPages;
    }

    public int dpi() {
        return renderDpi == null ? 150 : renderDpi;
    }

    public int programChunk() {
        return programPagesPerCall == null ? 3 : programPagesPerCall;
    }

    public int textbookChunk() {
        return textbookPagesPerCall == null ? 4 : textbookPagesPerCall;
    }

    public boolean vision() {
        return visionFallback == null || visionFallback;
    }

    public int minChars() {
        return minTextCharsPerPage == null ? 80 : minTextCharsPerPage;
    }

    public int workerCount() {
        return workers == null ? 2 : workers;
    }
}
