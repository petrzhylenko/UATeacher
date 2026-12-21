package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import ua.uateacher.common.domain.QuoteMatcher;
import ua.uateacher.common.domain.TextQuality;
import ua.uateacher.integration.pdf.PdfParser;

/**
 * Parses the parent's real textbooks (git-ignored, never committed — D-58) and prints how the pipeline would
 * treat them: text-layer coverage, Cyrillic share, pages that would go to vision. Run with
 * {@code ./gradlew :app:test -PrealDocs --tests '*RealDocumentsParsingTest'}. No model is called.
 */
@Tag("real-docs")
class RealDocumentsParsingTest {
    static final Path DOCS = Path.of("src/test/resources/docs");
    static final int MIN_LETTERS = 80; // uat.content.min-text-chars-per-page default

    static Stream<Path> documents() throws IOException {
        if (!Files.isDirectory(DOCS)) return Stream.empty();
        try (var s = Files.list(DOCS)) {
            return s.filter(p -> p.toString().toLowerCase().endsWith(".pdf")).sorted().toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("documents")
    void parse(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        assertThat(PdfParser.looksLikePdf(bytes)).isTrue();
        PdfParser parser = new PdfParser();
        int pages = parser.pageCount(bytes);
        int[] textPages = {0};
        int[] vision = {0};
        long[] letters = {0};
        long[] cyrillic = {0};
        long[] pngBytes = {0};
        StringBuilder samples = new StringBuilder();
        parser.parse(bytes, 72, raw -> {
            String text = TextQuality.repairCp1251Mojibake(raw.text());
            int n = 0;
            int c = 0;
            for (char ch : text.toCharArray()) {
                if (Character.isLetter(ch)) {
                    n++;
                    if (Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CYRILLIC) c++;
                }
            }
            letters[0] += n;
            cyrillic[0] += c;
            pngBytes[0] += raw.png().length;
            if (n >= MIN_LETTERS && TextQuality.cyrillicShare(text) >= 0.6) textPages[0]++;
            else vision[0]++;
            if (List.of(5, pages / 2).contains(raw.page())) {
                String t = QuoteMatcher.normalize(text);
                samples.append("  p")
                        .append(raw.page())
                        .append(": ")
                        .append(t, 0, Math.min(160, t.length()))
                        .append('\n');
            }
        });
        System.out.printf(
                "%n== %s%n  pages=%d  textLayerPages=%d  visionPages=%d  cyrillicShare=%.2f  avgPng(72dpi)=%dKB%n%s",
                file.getFileName(),
                pages,
                textPages[0],
                vision[0],
                letters[0] == 0 ? 0 : (double) cyrillic[0] / letters[0],
                pages == 0 ? 0 : pngBytes[0] / pages / 1024,
                samples);
        assertThat(pages).isPositive();
    }
}
