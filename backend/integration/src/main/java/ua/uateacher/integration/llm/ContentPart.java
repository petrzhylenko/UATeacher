package ua.uateacher.integration.llm;

/** One block of the dynamic (uncached) part of a prompt: text or a PNG/JPEG image. */
public sealed interface ContentPart {
    record Text(String text) implements ContentPart {}

    record Image(byte[] bytes, String mediaType) implements ContentPart {}

    static ContentPart text(String text) {
        return new Text(text);
    }

    static ContentPart png(byte[] bytes) {
        return new Image(bytes, "image/png");
    }
}
