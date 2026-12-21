package ua.uateacher.common.domain;

import java.nio.charset.Charset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Checks and repairs PDF text layers. Some textbooks embed fonts whose encoding maps Cyrillic to Latin-1
 * code points, so "Важливе" is extracted as "Âàæëèâå" (cp1251 bytes read as Latin-1). Such runs are mapped
 * back deterministically; a page that still is not mostly Cyrillic goes to vision transcription.
 */
@UtilityClass
public class TextQuality {
    private static final Charset CP1251 = Charset.forName("windows-1251");
    /**
     * Runs of Latin-1 letters (À–ÿ, plus ² ³ ¿ º ¯ ª ´ ¥, which are cp1251's І і ї є Ї Є ґ Ґ) possibly mixed with
     * already-correct Cyrillic і/ї/є/ґ and apostrophes.
     */
    private static final String LATIN1_UK = "\\u00C0-\\u00FF\\u00B2\\u00B3\\u00BF\\u00BA\\u00AF\\u00AA\\u00B4\\u00A5";

    private static final Pattern MOJIBAKE_RUN = Pattern.compile(
            "[" + LATIN1_UK + "][" + LATIN1_UK + "\\u0456\\u0457\\u0454\\u0491\\u0406\\u0407\\u0404\\u0490'’]*");

    /** Share of letters that are Cyrillic (0 when there are no letters). */
    public static double cyrillicShare(String text) {
        int letters = 0;
        int cyr = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC) cyr++;
            }
        }
        return letters == 0 ? 0 : (double) cyr / letters;
    }

    /** True when a meaningful part of the page's letters are Latin-1 accented letters (À–ÿ). */
    public static boolean looksLikeCp1251Mojibake(String text) {
        int letters = 0;
        int latin1 = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (c >= '\u00C0' && c <= '\u00FF') latin1++;
            }
        }
        return latin1 >= 20 && latin1 >= letters * 0.1;
    }

    /** Maps Latin-1 runs back through cp1251; text without mojibake is returned unchanged. */
    public static String repairCp1251Mojibake(String text) {
        if (!looksLikeCp1251Mojibake(text)) return text;
        Matcher m = MOJIBAKE_RUN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            StringBuilder run = new StringBuilder();
            for (char c : m.group().toCharArray()) {
                if (c >= '\u00A0' && c <= '\u00FF') run.append(new String(new byte[] {(byte) c}, CP1251));
                else run.append(c);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(run.toString()));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
