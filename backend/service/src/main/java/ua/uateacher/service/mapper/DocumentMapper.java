package ua.uateacher.service.mapper;

import java.util.List;
import java.util.Objects;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import ua.uateacher.common.domain.StringList;
import ua.uateacher.common.dto.DocumentDetailResponse;
import ua.uateacher.common.dto.DocumentSummaryResponse;
import ua.uateacher.common.dto.DocumentVersionResponse;
import ua.uateacher.common.dto.ExtractionRunResponse;
import ua.uateacher.common.dto.ProposalResponse;
import ua.uateacher.persistence.jpa.entity.Document;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.entity.ExtractionRun;
import ua.uateacher.persistence.jpa.entity.Proposal;

/** Documents, extraction runs and proposals → API DTOs (ARCH-06 §6.3). */
@Mapper
public interface DocumentMapper {
    DocumentVersionResponse version(DocumentVersion v);

    List<DocumentVersionResponse> versions(List<DocumentVersion> v);

    @Mapping(target = "id", source = "document.id")
    @Mapping(target = "latestVersion", source = "latestVersion")
    DocumentSummaryResponse summary(Document document, DocumentVersion latestVersion);

    @Mapping(target = "id", source = "document.id")
    @Mapping(target = "versions", source = "versions")
    DocumentDetailResponse detail(Document document, List<DocumentVersion> versions);

    @Mapping(target = "proposals", source = "proposalsCreated")
    ExtractionRunResponse run(ExtractionRun r);

    List<ExtractionRunResponse> runs(List<ExtractionRun> r);

    @Mapping(target = "type", source = "proposalType")
    ProposalResponse proposal(Proposal p);

    List<ProposalResponse> proposals(List<Proposal> p);

    default List<String> issues(StringList issues) {
        return Objects.isNull(issues) ? List.of() : issues.values();
    }
}
