package ua.uateacher.common.util;

import java.util.Locale;
import java.util.Map;
import lombok.experimental.UtilityClass;

/**
 * Official Ukrainian → Latin transliteration (КМУ №55, 27.01.2010), used to suggest a student login (ARCH-11 §3.2).
 * Є, Ї, Й, Ю, Я are written {@code ye, yi, y, yu, ya} at the start of a word; "зг" is {@code zgh}; the soft sign
 * and apostrophes are dropped.
 */
@UtilityClass
public class Transliteration {
    private static final Map<Character, String> LETTERS = Map.ofEntries(
            Map.entry('а', "a"),
            Map.entry('б', "b"),
            Map.entry('в', "v"),
            Map.entry('г', "h"),
            Map.entry('ґ', "g"),
            Map.entry('д', "d"),
            Map.entry('е', "e"),
            Map.entry('є', "ie"),
            Map.entry('ж', "zh"),
            Map.entry('з', "z"),
            Map.entry('и', "y"),
            Map.entry('і', "i"),
            Map.entry('ї', "i"),
            Map.entry('й', "i"),
            Map.entry('к', "k"),
            Map.entry('л', "l"),
            Map.entry('м', "m"),
            Map.entry('н', "n"),
            Map.entry('о', "o"),
            Map.entry('п', "p"),
            Map.entry('р', "r"),
            Map.entry('с', "s"),
            Map.entry('т', "t"),
            Map.entry('у', "u"),
            Map.entry('ф', "f"),
            Map.entry('х', "kh"),
            Map.entry('ц', "ts"),
            Map.entry('ч', "ch"),
            Map.entry('ш', "sh"),
            Map.entry('щ', "shch"),
            Map.entry('ь', ""),
            Map.entry('ю', "iu"),
            Map.entry('я', "ia"));
    private static final Map<Character, String> WORD_START =
            Map.of('є', "ye", 'ї', "yi", 'й', "y", 'ю', "yu", 'я', "ya");

    /** Lower-case transliteration; Latin letters, digits and other characters pass through unchanged. */
    public static String toLatin(String text) {
        String s = text.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(s.length() * 2);
        boolean wordStart = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean apostrophe = c == '\'' || c == 'ʼ' || c == '’';
            if (apostrophe) continue; // dropped; the next letter is not word-initial ("Знам'янка" → znamianka)
            if (c == 'г' && i > 0 && s.charAt(i - 1) == 'з') out.append("gh");
            else if (wordStart && WORD_START.containsKey(c)) out.append(WORD_START.get(c));
            else out.append(LETTERS.getOrDefault(c, String.valueOf(c)));
            wordStart = !Character.isLetter(c);
        }
        return out.toString();
    }
}
