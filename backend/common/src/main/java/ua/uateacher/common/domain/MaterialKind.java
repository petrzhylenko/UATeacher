package ua.uateacher.common.domain;

public enum MaterialKind {
    LESSON,
    THEORY,
    EXERCISE,
    READING_TEXT;

    /** Kinds a lesson's parts may have (the lesson itself is not a part). */
    public static boolean isPart(String kind) {
        return kind != null && switch (kind) {
            case "THEORY", "EXERCISE", "READING_TEXT" -> true;
            default -> false;
        };
    }
}
