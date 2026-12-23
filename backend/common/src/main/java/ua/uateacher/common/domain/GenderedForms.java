package ua.uateacher.common.domain;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Counts forms that give the student a grammatical gender in text addressed to them (D-120): «ти» followed by a
 * past-tense verb («ти зробив», «ти написала», «ти впорався») or a long adjective («ти уважний», «ти уважна»), and
 * «учень» / «учениця». The gender is unknown, so prompts ask for neutral wording; this only measures how often the model
 * misses, for a WARN without the text. A heuristic: it can miss forms and, rarely, count a neutral one.
 */
@UtilityClass
public class GenderedForms {
    private static final Pattern ADDRESSED = Pattern.compile(
            "(?<![\\p{L}'’])ти\\s+(?:(?:вже|теж|також|добре|правильно|уважно|все|усе|не)\\s+)?"
                    + "(\\p{L}{2,}(?:в|вся|ла|лася|ий|на|ла)|був|була)(?![\\p{L}'’])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ROLE = Pattern.compile(
            "(?<![\\p{L}'’])(учень|учениця|учня|учениці)(?![\\p{L}'’])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public int count(String text) {
        if (text == null || text.isBlank()) return 0;
        int n = 0;
        Matcher m = ADDRESSED.matcher(text);
        while (m.find()) n++;
        Matcher r = ROLE.matcher(text);
        while (r.find()) n++;
        return n;
    }
}
