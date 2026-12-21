package ua.uateacher.api.controller;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ua.uateacher.common.dto.DocumentDetailResponse;
import ua.uateacher.common.dto.DocumentSummaryResponse;
import ua.uateacher.common.dto.DocumentUploadRequest;
import ua.uateacher.common.dto.PageInfoResponse;
import ua.uateacher.common.dto.PageTextResponse;
import ua.uateacher.common.dto.UploadedResponse;
import ua.uateacher.common.dto.VersionStatusResponse;
import ua.uateacher.service.DocumentPageService;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.DocumentUploadService;

/** Document registry, upload and page viewer (ARCH-06 §6.3, S-04.1, S-04.6). */
@RestController
@RequestMapping("/api/parent")
@RequiredArgsConstructor
public class DocumentController {
    private final DocumentQueryService queries;
    private final DocumentUploadService uploads;
    private final DocumentPageService pages;

    @GetMapping("/documents")
    public List<DocumentSummaryResponse> documents() {
        return queries.documents();
    }

    @PostMapping(path = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public UploadedResponse upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("docType") String docType,
            @RequestParam("title") String title,
            @RequestParam(required = false) String subjectCode,
            @RequestParam(required = false) Integer gradeFrom,
            @RequestParam(required = false) Integer gradeTo,
            @RequestParam(required = false) String authors,
            @RequestParam(required = false) String publisher,
            @RequestParam(required = false) Integer publicationYear,
            @RequestParam(required = false) String isbn) {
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

    @GetMapping("/documents/{id}")
    public DocumentDetailResponse document(@PathVariable UUID id) {
        return queries.document(id);
    }

    @PostMapping(path = "/documents/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public UploadedResponse newVersion(@PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        return uploads.uploadNewVersion(id, bytes(file));
    }

    @GetMapping("/document-versions/{id}")
    public VersionStatusResponse version(@PathVariable UUID id) {
        return queries.versionStatus(id);
    }

    @PostMapping("/document-versions/{id}/reprocess")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void reprocess(@PathVariable UUID id) {
        uploads.reprocess(id);
    }

    @GetMapping("/document-versions/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(pages.file(id));
    }

    @GetMapping("/document-versions/{id}/pages")
    public List<PageInfoResponse> pages(@PathVariable UUID id) {
        return pages.pages(id);
    }

    /** Page image (PNG; ARCH-06 §3.10 names WebP, see decisions log D-83). */
    @GetMapping("/document-versions/{id}/pages/{n}")
    public ResponseEntity<byte[]> pageImage(@PathVariable UUID id, @PathVariable int n) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(pages.pageImage(id, n));
    }

    @GetMapping("/document-versions/{id}/pages/{n}/text")
    public PageTextResponse pageText(@PathVariable UUID id, @PathVariable int n) {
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
