package ua.uateacher.common.domain;

import java.text.Normalizer;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Verbatim-quote check for extracted items (SP-EXTRACT finding: models quote well, PDFs lay text out badly).
 * Both sides are normalized the same way — Unicode NFC, apostrophe and dash variants, quotes, soft hyphens,
 * words hyphenated across lines, and whitespace — before a substring test.
 */
@UtilityClass
public class QuoteMatcher {
    private static final Pattern HYPHEN_BREAK = Pattern.compile("(\\p{L})[-\u00AD]\\s*\\n\\s*(\\p{L})");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    public static String normalize(String s) {
        if (Objects.isNull(s)) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFC);
        t = HYPHEN_BREAK.matcher(t).replaceAll("$1$2");
        t = t.replace('\u00AD', ' ')
                .replaceAll("[\u2019\u02BC\u2018`\u00B4\u02B9]", "'")
                .replaceAll("[\u2010\u2011\u2012\u2013\u2014\u2015\u2212]", "-")
                .replaceAll("[\u00AB\u00BB\u201C\u201D\u201E\u201F]", "\"")
                .replace('\u00A0', ' ');
        return SPACES.matcher(t).replaceAll(" ").strip();
    }

    /** True if the normalized quote occurs in the normalized text. Blank quotes never match. */
    public static boolean contains(String text, String quote) {
        return indexOf(normalize(text), quote) >= 0;
    }

    /** Position of the quote in already-normalized text, or -1. Falls back to a case-insensitive match. */
    public static int indexOf(String normalizedText, String quote) {
        String q = normalize(quote);
        if (q.length() < 3) return -1;
        int i = normalizedText.indexOf(q);
        if (i >= 0) return i;
        return normalizedText.toLowerCase(java.util.Locale.ROOT).indexOf(q.toLowerCase(java.util.Locale.ROOT));
    }
}
