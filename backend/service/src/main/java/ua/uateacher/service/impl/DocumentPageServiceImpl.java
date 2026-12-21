package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ua.uateacher.common.domain.ParsedPage;
import ua.uateacher.common.dto.PageInfoResponse;
import ua.uateacher.common.dto.PageTextResponse;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.service.DocumentPageService;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.MediaService;
import ua.uateacher.service.ParsedDocumentService;

@Service
@RequiredArgsConstructor
public class DocumentPageServiceImpl implements DocumentPageService {
    private final DocumentQueryService queries;
    private final ParsedDocumentService parsed;
    private final MediaService media;

    @Override
    public List<PageInfoResponse> pages(UUID versionId) {
        return parsedPages(versionId).stream()
                .map(p -> new PageInfoResponse(
                        p.page(),
                        p.source().name(),
                        Objects.isNull(p.text()) ? 0 : p.text().length()))
                .toList();
    }

    @Override
    public PageTextResponse pageText(UUID versionId, int page) {
        ParsedPage p = page(versionId, page);
        return new PageTextResponse(p.page(), p.source().name(), p.text());
    }

    @Override
    public byte[] pageImage(UUID versionId, int page) {
        ParsedPage p = page(versionId, page);
        if (Objects.isNull(p.imageMediaId())) throw notFound("PageImage");
        return media.read(media.find(p.imageMediaId()).orElseThrow(() -> notFound("PageImage")));
    }

    @Override
    public byte[] file(UUID versionId) {
        UUID assetId = queries.view(versionId).version().getMediaAssetId();
        return media.read(media.find(assetId).orElseThrow(() -> notFound("File")));
    }

    private List<ParsedPage> parsedPages(UUID versionId) {
        queries.view(versionId);
        return parsed.load(RequestContext.householdId(), versionId).orElse(List.of());
    }

    private ParsedPage page(UUID versionId, int page) {
        return parsedPages(versionId).stream()
                .filter(p -> p.page() == page)
                .findFirst()
                .orElseThrow(() -> notFound("Page"));
    }
}
