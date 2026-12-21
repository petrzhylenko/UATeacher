package ua.uateacher.api.mcp;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.contract.model.CurriculumResponse;
import ua.uateacher.contract.model.CurriculumVersionResponse;
import ua.uateacher.contract.model.DocumentDetailResponse;
import ua.uateacher.contract.model.DocumentSummaryResponse;
import ua.uateacher.contract.model.LessonSummaryResponse;
import ua.uateacher.contract.model.MaterialDetailResponse;
import ua.uateacher.contract.model.PageTextResponse;
import ua.uateacher.contract.model.ProposalResponse;
import ua.uateacher.contract.model.SubjectResponse;
import ua.uateacher.contract.model.VersionStatusResponse;
import ua.uateacher.service.CurriculumQueryService;
import ua.uateacher.service.DocumentPageService;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.MaterialService;
import ua.uateacher.service.ProposalReviewService;
import ua.uateacher.service.SubjectService;

/**
 * Read-only MCP tools over the parent console (endpoint {@code /api/parent/mcp}). They call the same services as
 * the REST controllers, so household scoping and logging are identical. No tool changes data.
 */
@Component
@RequiredArgsConstructor
public class ParentConsoleTools {
    private final McpContext context;
    private final SubjectService subjects;
    private final DocumentQueryService documents;
    private final DocumentPageService pages;
    private final ProposalReviewService review;
    private final CurriculumQueryService curricula;
    private final MaterialService materials;

    @McpTool(name = "list_subjects", description = "School subjects of the catalog with their codes.")
    public List<SubjectResponse> listSubjects() {
        return context.call("list_subjects", subjects::subjects);
    }

    @McpTool(name = "list_documents", description = "The household's uploaded documents with their latest version.")
    public List<DocumentSummaryResponse> listDocuments() {
        return context.call("list_documents", documents::documents);
    }

    @McpTool(name = "get_document", description = "One document with all its versions.")
    public DocumentDetailResponse getDocument(@McpToolParam(description = "Document id (UUID)") UUID documentId) {
        return context.call("get_document", () -> documents.document(documentId));
    }

    @McpTool(
            name = "get_version_status",
            description = "Processing status of a document version: proposal counts by status and extraction runs.")
    public VersionStatusResponse getVersionStatus(
            @McpToolParam(description = "Document version id (UUID)") UUID versionId) {
        return context.call("get_version_status", () -> documents.versionStatus(versionId));
    }

    @McpTool(name = "get_page_text", description = "Parsed text of one page of a document version.")
    public PageTextResponse getPageText(
            @McpToolParam(description = "Document version id (UUID)") UUID versionId,
            @McpToolParam(description = "Page number, from 1") int page) {
        return context.call("get_page_text", () -> pages.pageText(versionId, page));
    }

    @McpTool(name = "list_proposals", description = "Extraction proposals of a document version, optionally by status.")
    public List<ProposalResponse> listProposals(
            @McpToolParam(description = "Document version id (UUID)") UUID versionId,
            @McpToolParam(description = "Only proposals in this status; absent for all", required = false)
                    ProposalStatus status) {
        return context.call("list_proposals", () -> review.list(versionId, status, 0, 200));
    }

    @McpTool(name = "list_curricula", description = "The household's curricula and the shared catalog, with versions.")
    public List<CurriculumResponse> listCurricula() {
        return context.call("list_curricula", curricula::curricula);
    }

    @McpTool(name = "get_curriculum_version", description = "A curriculum version with its subject trees.")
    public CurriculumVersionResponse getCurriculumVersion(
            @McpToolParam(description = "Curriculum version id (UUID)") UUID versionId) {
        return context.call("get_curriculum_version", () -> curricula.version(versionId));
    }

    @McpTool(name = "list_lessons", description = "Lessons created from approved textbooks; filters are optional.")
    public List<LessonSummaryResponse> listLessons(
            @McpToolParam(description = "Subject code, e.g. UKR_LANG", required = false) String subjectCode,
            @McpToolParam(description = "Grade 1-12", required = false) Integer grade) {
        return context.call("list_lessons", () -> materials.lessons(subjectCode, grade, null));
    }

    @McpTool(name = "get_material", description = "A lesson or material with its text, parts and competencies.")
    public MaterialDetailResponse getMaterial(@McpToolParam(description = "Material id (UUID)") UUID materialId) {
        return context.call("get_material", () -> materials.material(materialId));
    }
}
