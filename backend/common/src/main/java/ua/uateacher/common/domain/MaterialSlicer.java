package ua.uateacher.common.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * Cuts a lesson's page text into the texts of its materials, deterministically: each material runs from its
 * quote to the next material's quote (D-58: the material text is the textbook's text, not a model's rewrite).
 * A material whose quote is not found gets the text of its page.
 */
@UtilityClass
public class MaterialSlicer {
    public record Piece(int index, String text) {}

    public static List<Piece> slice(Pages.Range range, List<Integer> pagesOfMaterials, List<String> quotes) {
        int n = quotes.size();
        int[] start = new int[n];
        int searchFrom = 0;
        for (int i = 0; i < n; i++) {
            int pageOffset = range.offsetOf(pagesOfMaterials.get(i));
            int from = Math.max(searchFrom, pageOffset);
            int at = indexFrom(range.text(), quotes.get(i), from);
            if (at < 0) at = indexFrom(range.text(), quotes.get(i), 0);
            start[i] = at < 0 ? at : includeLeadingNumber(range.text(), at);
            if (at >= 0) searchFrom = at + 1;
        }
        List<Piece> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String text;
            if (start[i] < 0) {
                text = pageText(range, pagesOfMaterials.get(i));
            } else {
                int end = range.text().length();
                for (int j = i + 1; j < n; j++) {
                    if (start[j] > start[i]) {
                        end = start[j];
                        break;
                    }
                }
                text = range.text().substring(start[i], end).strip();
            }
            out.add(new Piece(i, text));
        }
        return out;
    }

    private static final java.util.regex.Pattern LEADING_NUMBER =
            java.util.regex.Pattern.compile("(?:§\\s*)?\\d{1,4}\\s*[.)]\\s*$");

    /** Moves the start back over an exercise or paragraph number right before the quote ("125. ", "§3. "). */
    static int includeLeadingNumber(String text, int at) {
        int from = Math.max(0, at - 12);
        var m = LEADING_NUMBER.matcher(text.substring(from, at));
        return m.find() ? from + m.start() : at;
    }

    private static int indexFrom(String text, String quote, int from) {
        if (from >= text.length()) return -1;
        int i = QuoteMatcher.indexOf(text.substring(from), quote);
        return i < 0 ? -1 : from + i;
    }

    private static String pageText(Pages.Range range, int page) {
        var offs = range.pageOffsets();
        Integer start = offs.get(page);
        if (Objects.isNull(start)) return "";
        var next = offs.higherEntry(page);
        int end = Objects.isNull(next) ? range.text().length() : next.getValue();
        return range.text().substring(start, end).strip();
    }
}
