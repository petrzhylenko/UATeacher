package ua.uateacher.common.domain;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Page texts by page number, with the quote checks used by both extractors. */
public final class Pages {
    private final TreeMap<Integer, String> text = new TreeMap<>();

    public Pages(List<ParsedPage> pages) {
        for (ParsedPage p : pages) text.put(p.page(), Objects.requireNonNullElse(p.text(), ""));
    }

    public Pages(Map<Integer, String> texts) {
        text.putAll(texts);
    }

    public String text(int page) {
        return text.getOrDefault(page, "");
    }

    public boolean has(int page) {
        return text.containsKey(page);
    }

    /** The quote is on the page, or (for content that flows over) on the next one. */
    public boolean quoteOn(int page, String quote) {
        return QuoteMatcher.contains(text(page), quote)
                || QuoteMatcher.contains(text(page) + "\n" + text(page + 1), quote);
    }

    /** Normalized text of pages first..last, with each page's start offset. */
    public Range range(int first, int last) {
        StringBuilder sb = new StringBuilder();
        TreeMap<Integer, Integer> offsets = new TreeMap<>();
        for (int p = first; p <= last; p++) {
            if (!text.containsKey(p)) continue;
            if (!sb.isEmpty()) sb.append('\n');
            offsets.put(p, sb.length());
            sb.append(QuoteMatcher.normalize(text.get(p)));
        }
        return new Range(sb.toString(), offsets);
    }

    public record Range(String text, TreeMap<Integer, Integer> pageOffsets) {
        public int offsetOf(int page) {
            var e = pageOffsets.floorEntry(page);
            return Objects.isNull(e) ? 0 : e.getValue();
        }
    }
}
