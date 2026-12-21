package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.Buckets;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.common.domain.MediaKind;
import ua.uateacher.common.domain.Retention;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Hashes;
import ua.uateacher.common.util.Ids;
import ua.uateacher.common.util.TextUtils;
import ua.uateacher.contract.model.UploadedResponse;
import ua.uateacher.messaging.producer.DocumentJobProducer;
import ua.uateacher.persistence.jpa.entity.Document;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.entity.MediaAsset;
import ua.uateacher.persistence.jpa.repository.DocumentRepository;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.DocumentUploadService;
import ua.uateacher.service.MediaService;
import ua.uateacher.service.model.DocumentUploadRequest;
import ua.uateacher.service.validation.DocumentValidator;
import ua.uateacher.service.validation.DocumentValidator.ValidUpload;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentUploadServiceImpl implements DocumentUploadService {
    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final DocumentQueryService queries;
    private final MediaService media;
    private final AuditService audit;
    private final DocumentJobProducer jobs;
    private final DocumentValidator validator;

    @Override
    @Transactional
    public UploadedResponse upload(DocumentUploadRequest u) {
        ValidUpload valid = validator.validateUpload(u);
        Document document = documents.insert(Document.builder()
                .id(Ids.next())
                .householdId(RequestContext.householdId())
                .docType(valid.type())
                .title(valid.title())
                .authors(TextUtils.blankToNull(u.authors()))
                .publisher(TextUtils.blankToNull(u.publisher()))
                .publicationYear(u.publicationYear())
                .isbn(TextUtils.blankToNull(u.isbn()))
                .subjectId(valid.subjectId())
                .gradeFrom(valid.gradeFrom())
                .gradeTo(valid.gradeTo())
                .createdByParentId(RequestContext.actor().uuid())
                .build());
        UUID versionId = addVersion(document.getId(), u.bytes());
        audit.record(AuditEntry.of(
                "DOCUMENT_UPLOADED",
                "Document",
                document.getId(),
                Map.of(
                        "docType", valid.type().name(),
                        "documentVersionId", versionId.toString(),
                        "sizeBytes", u.bytes().length)));
        log.info(
                "Document {} uploaded: {} {} grades {}-{}, version {} ({} bytes)",
                document.getId(),
                valid.type(),
                u.subjectCode(),
                valid.gradeFrom(),
                valid.gradeTo(),
                versionId,
                u.bytes().length);
        return new UploadedResponse(document.getId(), versionId);
    }

    @Override
    @Transactional
    public UploadedResponse uploadNewVersion(UUID documentId, byte[] bytes) {
        documents
                .findByIdAndHouseholdId(documentId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Document"));
        validator.validateFile(bytes);
        UUID versionId = addVersion(documentId, bytes);
        audit.record(AuditEntry.of(
                "DOCUMENT_VERSION_UPLOADED",
                "Document",
                documentId,
                Map.of("documentVersionId", versionId.toString())));
        log.info("New version {} of document {} uploaded ({} bytes)", versionId, documentId, bytes.length);
        return new UploadedResponse(documentId, versionId);
    }

    @Override
    @Transactional
    public void reprocess(UUID versionId) {
        DocumentVersion v = queries.view(versionId).version();
        validator.requireReprocessable(v);
        DocumentVersionStatus before = v.getStatus();
        v.setStatus(DocumentVersionStatus.UPLOADED);
        v.setStatusReason(null);
        versions.save(v);
        jobs.requestProcessing(versionId);
        log.info("Version {} queued for reprocessing (was {})", versionId, before);
    }

    private UUID addVersion(UUID documentId, byte[] bytes) {
        UUID h = RequestContext.householdId();
        String sha = Hashes.sha256(bytes);
        validator.requireNotDuplicate(h, sha);
        UUID versionId = Ids.next();
        MediaAsset asset = media.put(
                h,
                RequestContext.actor(),
                MediaKind.PDF,
                Buckets.DOCUMENTS,
                h + "/" + documentId + "/" + versionId + ".pdf",
                "application/pdf",
                bytes,
                Retention.PERMANENT);
        versions.save(DocumentVersion.builder()
                .id(versionId)
                .documentId(documentId)
                .versionNo(versions.nextVersionNo(documentId))
                .mediaAssetId(asset.getId())
                .sha256(sha)
                .status(DocumentVersionStatus.UPLOADED)
                .uploadedByParentId(RequestContext.actor().uuid())
                .build());
        jobs.requestProcessing(versionId);
        return versionId;
    }
}
