package ua.uateacher.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ua.uateacher.common.domain.Buckets;
import ua.uateacher.common.domain.MediaKind;
import ua.uateacher.common.domain.PageSource;
import ua.uateacher.common.domain.ParsedPage;
import ua.uateacher.common.domain.Retention;
import ua.uateacher.common.domain.TextQuality;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.pdf.PdfParser;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.MediaService;
import ua.uateacher.service.PageParsingService;
import ua.uateacher.service.ParsedDocumentService;
import ua.uateacher.service.config.properties.ContentProperties;
import ua.uateacher.service.exception.DocumentRejectedException;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.model.ParseResult;

/**
 * Stage 1 of processing (S-04.2): page text from the PDF text layer, a PNG of every page for the viewer, and a
 * vision transcription for pages whose text layer is missing or too thin (configurable).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PageParsingServiceImpl implements PageParsingService {
    static final String TRANSCRIBE_PROMPT = "transcribe-page";
    static final String TRANSCRIBE_VERSION = "v1";
    /** Below this share of Cyrillic letters a text layer is considered broken (Ukrainian documents). */
    static final double MIN_CYRILLIC_SHARE = 0.6;

    private final PdfParser pdf;
    private final MediaService media;
    private final ParsedDocumentService store;
    private final AiGateway ai;
    private final ContentProperties props;

    @Override
    public ParseResult parse(DocumentVersionView v) {
        UUID h = RequestContext.householdId();
        byte[] bytes = media.read(media.find(v.version().getMediaAssetId()).orElseThrow());
        int count;
        try {
            count = pdf.pageCount(bytes);
        } catch (PdfParser.InvalidPdfException e) {
            throw new DocumentRejectedException("PDF_UNREADABLE", e.getMessage());
        }
        if (count > props.maxPagesOr())
            throw new DocumentRejectedException("TOO_MANY_PAGES", count + " pages > " + props.maxPagesOr());
        if (count == 0) throw new DocumentRejectedException("PDF_EMPTY", "The PDF has no pages");

        log.info(
                "Parsing document version {}: {} pages at {} dpi (vision fallback {})",
                v.id(),
                count,
                props.dpi(),
                props.vision());
        List<ParsedPage> pages = new ArrayList<>();
        int[] textPages = {0};
        int[] ocrPages = {0};
        pdf.parse(bytes, props.dpi(), raw -> {
            var image = media.put(
                    h,
                    RequestContext.actor(),
                    MediaKind.PAGE_IMAGE,
                    Buckets.PAGE_IMAGES,
                    h + "/" + v.id() + "/p" + raw.page() + ".png",
                    "image/png",
                    raw.png(),
                    Retention.PERMANENT);
            String text = TextQuality.repairCp1251Mojibake(raw.text());
            PageSource source = PageSource.TEXT_LAYER;
            boolean usable = letters(text) >= props.minChars() && TextQuality.cyrillicShare(text) >= MIN_CYRILLIC_SHARE;
            if (usable) {
                textPages[0]++;
            } else {
                ocrPages[0]++;
                source = text.isBlank() ? PageSource.NONE : PageSource.TEXT_LAYER;
                if (props.vision()) {
                    String transcribed = transcribe(v, raw.page(), raw.png());
                    if (Objects.nonNull(transcribed)
                            && (letters(transcribed) > letters(text)
                                    || TextQuality.cyrillicShare(transcribed) > TextQuality.cyrillicShare(text))) {
                        text = transcribed;
                        source = PageSource.VISION;
                    }
                }
            }
            log.debug("Page {} of {}: {} letters, source {}", raw.page(), v.id(), letters(text), source);
            pages.add(new ParsedPage(raw.page(), text, source, image.getId()));
        });
        String ref = store.save(h, v.id(), pages);
        log.info(
                "Parsed document version {}: {} pages, {} with text layer, {} needing OCR",
                v.id(),
                count,
                textPages[0],
                ocrPages[0]);
        return new ParseResult(pages, ref, textPages[0] > 0, ocrPages[0] > 0);
    }

    private String transcribe(DocumentVersionView v, int page, byte[] png) {
        try {
            var result = ai.call(LlmRequest.builder()
                    .purpose("TRANSCRIBE_PAGE")
                    .promptName(TRANSCRIBE_PROMPT)
                    .promptVersion(TRANSCRIBE_VERSION)
                    .tier(ModelTier.EXTRACTION)
                    .effort(Effort.LOW)
                    .part(ContentPart.png(png))
                    .part(ContentPart.text("Сторінка " + page + ". Перепиши текст сторінки."))
                    .maxTokens(8000)
                    .relatedEntityType("DocumentVersion")
                    .relatedEntityId(v.id())
                    .build());
            store.saveTranscription(RequestContext.householdId(), v.id(), page, result.text(), result.invocationId());
            return result.text().strip();
        } catch (AiException e) {
            if (e.retryable()) throw e;
            log.warn("Vision transcription of page {} of {} failed: {}", page, v.id(), e.getMessage());
            return null;
        }
    }

    static int letters(String s) {
        if (Objects.isNull(s)) return 0;
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) n++;
        return n;
    }
}
