package ua.uateacher.common.domain;

import lombok.experimental.UtilityClass;

/** Logical bucket names (ARCH-02 §16). */
@UtilityClass
public class Buckets {
    public static final String DOCUMENTS = "documents";
    public static final String PAGE_IMAGES = "page-images";
    public static final String MEDIA_RAW = "media-raw";
    public static final String REPORTS = "reports";
    public static final String ILLUSTRATIONS = "illustrations";

    public static final java.util.List<String> ALL =
            java.util.List.of(DOCUMENTS, PAGE_IMAGES, MEDIA_RAW, REPORTS, ILLUSTRATIONS);
}
