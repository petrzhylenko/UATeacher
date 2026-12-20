package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.common.dto.PageInfoResponse;
import ua.uateacher.common.dto.PageTextResponse;

/** The page viewer of the review screen (S-04.6): page list, text, rendered image and the original file. */
public interface DocumentPageService {
    List<PageInfoResponse> pages(UUID versionId);

    PageTextResponse pageText(UUID versionId, int page);

    byte[] pageImage(UUID versionId, int page);

    byte[] file(UUID versionId);
}
