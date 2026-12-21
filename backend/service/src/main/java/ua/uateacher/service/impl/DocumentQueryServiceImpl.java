package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.DocumentDetailResponse;
import ua.uateacher.contract.model.DocumentSummaryResponse;
import ua.uateacher.contract.model.VersionStatusResponse;
import ua.uateacher.persistence.jpa.entity.Document;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.repository.DocumentRepository;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.persistence.jpa.repository.ExtractionRunRepository;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.mapper.DocumentMapper;
import ua.uateacher.service.model.DocumentVersionView;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentQueryServiceImpl implements DocumentQueryService {
    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final ProposalRepository proposals;
    private final ExtractionRunRepository runs;
    private final DocumentMapper mapper;

    @Override
    public List<DocumentSummaryResponse> documents() {
        return documents.findByHouseholdIdOrderByCreatedAtDesc(RequestContext.householdId()).stream()
                .flatMap(d -> versions.findFirstByDocumentIdOrderByVersionNoDesc(d.getId()).stream()
                        .map(latest -> mapper.summary(d, latest)))
                .toList();
    }

    @Override
    public DocumentDetailResponse document(UUID documentId) {
        Document d = documents
                .findByIdAndHouseholdId(documentId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Document"));
        return mapper.detail(d, versions.findByDocumentIdOrderByVersionNoDesc(documentId));
    }

    @Override
    public VersionStatusResponse versionStatus(UUID versionId) {
        DocumentVersion v = view(versionId).version();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ProposalStatus s : ProposalStatus.values())
            counts.put(s.name(), (int) proposals.countByDocumentVersionIdAndStatus(versionId, s));
        return new VersionStatusResponse(
                mapper.version(v), counts, mapper.runs(runs.findByDocumentVersionIdOrderByStartedAtDesc(versionId)));
    }

    @Override
    public DocumentVersionView view(UUID versionId) {
        return versions.findInHousehold(versionId, RequestContext.householdId())
                .map(v -> new DocumentVersionView(
                        documents.findById(v.getDocumentId()).orElseThrow(), v))
                .orElseThrow(() -> notFound("DocumentVersion"));
    }
}
