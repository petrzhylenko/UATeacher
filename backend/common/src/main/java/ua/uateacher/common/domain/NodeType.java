package ua.uateacher.common.domain;

/** Display levels Section → Topic → Subtopic; levels may be skipped, never reversed (C6). */
public enum NodeType {
    SECTION,
    TOPIC,
    SUBTOPIC;

    public boolean canContain(NodeType child) {
        return child.ordinal() > this.ordinal();
    }

    /** Node type for depth (0-based) of an extracted heading path of the given length. */
    public static NodeType forDepth(int depth, int pathLength) {
        if (pathLength == 1) return TOPIC;
        if (depth == 0) return SECTION;
        return depth == 1 ? TOPIC : SUBTOPIC;
    }
}
