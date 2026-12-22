package ua.uateacher.common.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Normalization for comparing a student's short written answer with accepted forms (S-07.2): Unicode NFC, all
 * apostrophe variants as {@code ʼ}, Latin look-alike letters as Cyrillic, lower case, collapsed whitespace, and no
 * trailing sentence punctuation. Letters that are spelling in Ukrainian ({@code ґ}/{@code г}, {@code і}/{@code и},
 * {@code є}/{@code е}, {@code ї}/{@code і}) are kept apart: confusing them is a spelling error.
 */
@UtilityClass
public class UkrainianText {
    private static final Pattern APOSTROPHES = Pattern.compile("['`´‘’ʹʻʼ′＇]");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern TRAILING = Pattern.compile("[.!?,;:…]+$");
    private static final String LATIN = "aceiopxyACEIOPXYTHKMB";
    private static final String CYRILLIC = "асеіорхуАСЕІОРХУТНКМВ";

    public String normalize(String s) {
        if (Objects.isNull(s)) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFC);
        n = APOSTROPHES.matcher(n).replaceAll("ʼ");
        StringBuilder sb = new StringBuilder(n.length());
        for (char c : n.toCharArray()) {
            int i = LATIN.indexOf(c);
            sb.append(i >= 0 && hasCyrillicNeighbourhood(n) ? CYRILLIC.charAt(i) : c);
        }
        n = sb.toString().toLowerCase(Locale.forLanguageTag("uk"));
        n = SPACES.matcher(n.strip()).replaceAll(" ");
        return TRAILING.matcher(n).replaceAll("").strip();
    }

    /** True if both normalize to the same text. */
    public boolean sameAnswer(String given, String accepted) {
        String g = normalize(given);
        return !g.isEmpty() && g.equals(normalize(accepted));
    }

    /** Look-alike Latin letters are replaced only in text that is mostly Cyrillic, so Latin answers stay Latin. */
    private boolean hasCyrillicNeighbourhood(String s) {
        int cyr = 0;
        int lat = 0;
        for (char c : s.toCharArray()) {
            if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC) cyr++;
            else if (c < 128 && Character.isLetter(c)) lat++;
        }
        return cyr > lat;
    }
}
