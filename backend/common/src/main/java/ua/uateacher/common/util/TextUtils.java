package ua.uateacher.common.util;

import lombok.experimental.UtilityClass;
import org.springframework.util.StringUtils;

@UtilityClass
public class TextUtils {
    /** The stripped text, or null when it is null or blank. */
    public String blankToNull(String s) {
        return StringUtils.hasText(s) ? s.strip() : null;
    }
}
