package ua.uateacher.api.controller;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ua.uateacher.common.domain.DocType;
import ua.uateacher.contract.api.DocumentsApi;
import ua.uateacher.contract.model.DocumentDetailResponse;
import ua.uateacher.contract.model.DocumentSummaryResponse;
import ua.uateacher.contract.model.PageInfoResponse;
import ua.uateacher.contract.model.PageTextResponse;
import ua.uateacher.contract.model.UploadedResponse;
import ua.uateacher.contract.model.VersionStatusResponse;
import ua.uateacher.service.DocumentPageService;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.DocumentUploadService;
import ua.uateacher.service.model.DocumentUploadRequest;

/** Document registry, upload and page viewer (S-04.1, S-04.6); routes and statuses come from the contract. */
@RestController
@RequiredArgsConstructor
public class DocumentController implements DocumentsApi {
    private final DocumentQueryService queries;
    private final DocumentUploadService uploads;
    private final DocumentPageService pages;

    @Override
    public List<DocumentSummaryResponse> listDocuments() {
        return queries.documents();
    }

    @Override
    public UploadedResponse uploadDocument(
            MultipartFile file,
            DocType docType,
            String title,
            String subjectCode,
            Integer gradeFrom,
            Integer gradeTo,
            String authors,
            String publisher,
            Integer publicationYear,
            String isbn) {
        return uploads.upload(DocumentUploadRequest.builder()
                .docType(docType)
                .title(title)
                .subjectCode(subjectCode)
                .gradeFrom(gradeFrom)
                .gradeTo(gradeTo)
                .authors(authors)
                .publisher(publisher)
                .publicationYear(publicationYear)
                .isbn(isbn)
                .fileName(file.getOriginalFilename())
                .bytes(bytes(file))
                .build());
    }

    @Override
    public DocumentDetailResponse getDocument(UUID id) {
        return queries.document(id);
    }

    @Override
    public UploadedResponse uploadDocumentVersion(UUID id, MultipartFile file) {
        return uploads.uploadNewVersion(id, bytes(file));
    }

    @Override
    public VersionStatusResponse getVersionStatus(UUID id) {
        return queries.versionStatus(id);
    }

    @Override
    public void reprocessVersion(UUID id) {
        uploads.reprocess(id);
    }

    /** Cache headers: {@code WebConfig}. */
    @Override
    public Resource getVersionFile(UUID id) {
        return new ByteArrayResource(pages.file(id));
    }

    @Override
    public List<PageInfoResponse> listPages(UUID id) {
        return pages.pages(id);
    }

    @Override
    public Resource getPageImage(UUID id, Integer n) {
        return new ByteArrayResource(pages.pageImage(id, n));
    }

    @Override
    public PageTextResponse getPageText(UUID id, Integer n) {
        return pages.pageText(id, n);
    }

    private static byte[] bytes(MultipartFile f) {
        try {
            return f.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
