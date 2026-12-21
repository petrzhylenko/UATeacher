package ua.uateacher.common.domain;

import java.util.Objects;

public enum MaterialKind {
    LESSON,
    THEORY,
    EXERCISE,
    READING_TEXT;

    /** Kinds a lesson's parts may have (the lesson itself is not a part). */
    public static boolean isPart(String kind) {
        return Objects.nonNull(kind)
                && switch (kind) {
                    case "THEORY", "EXERCISE", "READING_TEXT" -> true;
                    default -> false;
                };
    }
}
