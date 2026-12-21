package ua.uateacher.integration.llm;

import java.util.Collection;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Prompt hygiene (ARCH-09 §6–§7, T-05.3.2, T-05.3.3). Untrusted text (PDF pages, student answers) is wrapped
 * in a labeled tag and any look-alike tag inside it is neutralized, so the text cannot close the wrapper and
 * pose as instructions. Personal names are replaced by a role word before a prompt is built.
 */
@UtilityClass
public class PromptGuard {
    private static final Pattern TAG_NAME = Pattern.compile("[a-z_]{1,40}");

    public static String untrusted(String tag, String attributes, String text) {
        if (!TAG_NAME.matcher(tag).matches()) throw new IllegalArgumentException("bad tag " + tag);
        String safe = text.replace("<" + tag, "‹" + tag).replace("</" + tag, "‹/" + tag);
        String attrs = Objects.isNull(attributes) || attributes.isBlank() ? "" : " " + attributes;
        return "<" + tag + attrs + ">\n" + safe + "\n</" + tag + ">";
    }

    /** Replaces each name (case-insensitive, whole word) by the role word, e.g. "учень". */
    public static String minimize(String text, Collection<String> names, String roleWord) {
        String out = text;
        for (String n : names) {
            if (Objects.isNull(n) || n.isBlank()) continue;
            out = Pattern.compile("(?iu)(?<![\\p{L}])" + Pattern.quote(n.strip()) + "(?![\\p{L}])")
                    .matcher(out)
                    .replaceAll(java.util.regex.Matcher.quoteReplacement(roleWord));
        }
        return out;
    }
}
