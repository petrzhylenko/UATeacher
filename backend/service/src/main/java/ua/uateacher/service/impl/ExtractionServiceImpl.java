package ua.uateacher.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Candidate;
import ua.uateacher.common.domain.DependencyCandidates;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.PageSource;
import ua.uateacher.common.domain.Pages;
import ua.uateacher.common.domain.ParsedPage;
import ua.uateacher.common.domain.ProgramCandidates;
import ua.uateacher.common.domain.ProposalStatus;
import ua.uateacher.common.domain.ProposalType;
import ua.uateacher.common.domain.RunStatus;
import ua.uateacher.common.domain.StringList;
import ua.uateacher.common.domain.TextbookCandidates;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.llm.PromptGuard;
import ua.uateacher.persistence.jpa.entity.ExtractionRun;
import ua.uateacher.persistence.jpa.entity.Proposal;
import ua.uateacher.persistence.jpa.entity.Subject;
import ua.uateacher.persistence.jpa.repository.ExtractionRunRepository;
import ua.uateacher.persistence.jpa.repository.ProposalRepository;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.CompetencyQueryService;
import ua.uateacher.service.ExtractionService;
import ua.uateacher.service.SubjectService;
import ua.uateacher.service.config.properties.ContentProperties;
import ua.uateacher.service.exception.DocumentRejectedException;
import ua.uateacher.service.model.CompetencyView;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.model.ExtractionOutcome;

/**
 * Stage 2 of processing (S-04.3, S-04.4): pages go to the model in small chunks with the versioned extraction
 * prompt; outputs are checked deterministically and stored as PENDING proposals. A chunk whose output stays
 * invalid is counted and skipped; provider outages abort the run so it can be retried (D-87).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ExtractionServiceImpl implements ExtractionService {
    static final String PROGRAM_PROMPT = "extract-program";
    static final String DEPENDENCY_PROMPT = "propose-dependencies";
    static final String TEXTBOOK_PROMPT = "extract-textbook";
    static final String VERSION = "v1";
    /** v2: links only to the outcomes a lesson is mainly about, at most 3 (UATCHR-0050). */
    static final String TEXTBOOK_VERSION = "v2";

    private static final JsonMapper JSON = JsonMapper.shared();

    private final AiGateway ai;
    private final SubjectService subjects;
    private final CompetencyQueryService competencies;
    private final ProposalRepository proposals;
    private final ExtractionRunRepository runs;
    private final ContentProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    private record Collected(List<Candidate> candidates, int failed) {}

    @Override
    public ExtractionOutcome run(DocumentVersionView v, ExtractionKind kind, List<ParsedPage> parsed) {
        UUID h = RequestContext.householdId();
        int chunkSize = kind == ExtractionKind.PROGRAM ? props.programChunk() : props.textbookChunk();
        List<List<ParsedPage>> chunks = chunks(parsed, chunkSize);
        String prompt = kind == ExtractionKind.PROGRAM
                ? PROGRAM_PROMPT + "/" + VERSION
                : TEXTBOOK_PROMPT + "/" + TEXTBOOK_VERSION;
        log.info(
                "Extraction {} of version {} started: {} pages in {} chunks of {}",
                kind,
                v.id(),
                parsed.size(),
                chunks.size(),
                chunkSize);
        ExtractionRun run = tx.execute(s -> {
            proposals.deleteUnapplied(v.id());
            return runs.insert(ExtractionRun.builder()
                    .id(Ids.next())
                    .householdId(h)
                    .documentVersionId(v.id())
                    .kind(kind)
                    .promptVersion(prompt)
                    .status(RunStatus.RUNNING)
                    .chunksTotal(chunks.size())
                    .startedAt(clock.instant())
                    .build());
        });
        Pages pages = new Pages(parsed);
        Subject subject = Objects.isNull(v.subjectId())
                ? null
                : subjects.find(v.subjectId()).orElse(null);
        try {
            Collected r = switch (kind) {
                case PROGRAM -> program(v, run.getId(), chunks, pages, subject);
                case TEXTBOOK -> textbook(v, run.getId(), chunks, pages, subject);
            };
            log.info(
                    "Extraction run {} of version {}: {} candidates, {}/{} chunks invalid",
                    run.getId(),
                    v.id(),
                    r.candidates().size(),
                    r.failed(),
                    chunks.size());
            if (r.failed() == chunks.size() && !chunks.isEmpty()) {
                finish(run.getId(), RunStatus.FAILED, 0, "ALL_CHUNKS_INVALID");
                throw new DocumentRejectedException("EXTRACTION_FAILED", "No chunk produced valid output");
            }
            tx.executeWithoutResult(s -> {
                int ordinal = 1;
                List<UUID> ids = new ArrayList<>();
                for (Candidate c : r.candidates())
                    ids.add(proposals
                            .save(proposal(h, v.id(), run.getId(), ordinal++, withProposalIds(c, ids)))
                            .getId());
                finishInTx(
                        run.getId(),
                        RunStatus.SUCCEEDED,
                        r.candidates().size(),
                        r.failed() > 0 ? "SOME_CHUNKS_INVALID" : null);
            });
            return new ExtractionOutcome(r.candidates().size(), chunks.size(), r.failed());
        } catch (AiException e) {
            log.error("Extraction run {} of version {} aborted: {}", run.getId(), v.id(), e.getMessage());
            finish(run.getId(), RunStatus.FAILED, 0, "AI_" + e.reason());
            throw e;
        }
    }

    private Collected program(
            DocumentVersionView v, UUID runId, List<List<ParsedPage>> chunks, Pages pages, Subject subject) {
        String feature =
                "Предмет: " + subjectName(subject) + "\nКласи: " + grades(v) + "\nДокумент: навчальна програма";
        var checker = new ProgramCandidates(pages, v.gradeFrom(), v.gradeTo());
        List<Candidate> out = new ArrayList<>();
        int failed = 0;
        for (List<ParsedPage> chunk : chunks) {
            // a chunk may start inside a section whose headings are on earlier pages (UATCHR-0043)
            String context = checker.currentPath().isEmpty()
                    ? feature
                    : feature + "\nЗаголовки, що діють на початку цих сторінок (надруковані на попередніх сторінках;"
                            + " став їх на початок nodePath, доки на сторінках не з'явиться новий заголовок): "
                            + String.join(" › ", checker.currentPath());
            LlmResult r =
                    call(v, PROGRAM_PROMPT, context, chunk, "Витягни очікувані результати навчання з цих сторінок.");
            if (Objects.isNull(r)) failed++;
            else out.addAll(checker.from(r.json(), pageNumbers(chunk), r.invocationId()));
            chunkDone(runId, Objects.isNull(r));
        }
        out.addAll(dependencies(v, feature, out));
        return new Collected(out, failed);
    }

    /**
     * Prerequisite links between the run's outcomes (D-118, S-04.3): one call after the chunks. Programs print no
     * prerequisites, so the links are the model's proposal, reviewed like the outcomes; without them the diagnostic and
     * gating have no graph. A failed call only leaves the run without links.
     */
    private List<Candidate> dependencies(DocumentVersionView v, String feature, List<Candidate> competencies) {
        if (competencies.size() < 2) return List.of();
        var request = LlmRequest.builder()
                .purpose("PROPOSE_DEPENDENCIES")
                .promptName(DEPENDENCY_PROMPT)
                .promptVersion(VERSION)
                .tier(ModelTier.EXTRACTION)
                .effort(Effort.MEDIUM)
                .featureContext(feature)
                .maxTokens(32000)
                .relatedEntityType("DocumentVersion")
                .relatedEntityId(v.id())
                .part(ContentPart.text(
                        PromptGuard.untrusted("program_outcomes", "", DependencyCandidates.outcomes(competencies))))
                .part(ContentPart.text("Запропонуй залежності між цими результатами навчання."))
                .build();
        try {
            LlmResult r = ai.call(request);
            List<Candidate> links = DependencyCandidates.from(r.json(), competencies, r.invocationId());
            log.info(
                    "Version {}: {} prerequisite link(s) proposed for {} outcomes",
                    v.id(),
                    links.size(),
                    competencies.size());
            return links;
        } catch (AiException e) {
            if (e.reason() == AiException.Reason.INVALID_OUTPUT || e.reason() == AiException.Reason.REFUSED) {
                log.warn("Prerequisite links of version {} skipped: {}", v.id(), e.getMessage());
                return List.of();
            }
            throw e;
        }
    }

    /** A dependency candidate refers to outcomes by index; the proposal refers to their proposals. */
    private static Candidate withProposalIds(Candidate c, List<UUID> savedIds) {
        if (!DependencyCandidates.TYPE.equals(c.type())) return c;
        Map<String, Object> payload = new LinkedHashMap<>(c.payload());
        payload.put("competencyProposalId", savedIds.get((int) payload.remove(DependencyCandidates.COMPETENCY_INDEX)));
        payload.put(
                "prerequisiteProposalId", savedIds.get((int) payload.remove(DependencyCandidates.PREREQUISITE_INDEX)));
        return new Candidate(
                c.type(),
                c.sourcePage(),
                c.sourceQuote(),
                c.quoteVerified(),
                c.confidence(),
                c.issues(),
                payload,
                c.modelInvocationId());
    }

    private Collected textbook(
            DocumentVersionView v, UUID runId, List<List<ParsedPage>> chunks, Pages pages, Subject subject) {
        Map<String, UUID> refs = new LinkedHashMap<>();
        StringBuilder outcomes = new StringBuilder();
        if (Objects.nonNull(subject)) {
            List<CompetencyView> list = new ArrayList<>();
            for (int g = v.gradeFrom(); g <= v.gradeTo(); g++) list.addAll(competencies.active(subject.getId(), g));
            int i = 1;
            for (CompetencyView c : list) {
                String ref = "C" + i++;
                refs.put(ref, c.id());
                outcomes.append(ref)
                        .append(" [")
                        .append(c.code())
                        .append("] ")
                        .append(c.statement())
                        .append('\n');
            }
        }
        String feature = "Предмет: " + subjectName(subject)
                + "\nКлас: " + grades(v)
                + "\nДокумент: " + v.title()
                + "\n\nОчікувані результати (для competencyRefs):\n"
                + (outcomes.isEmpty() ? "(список не надано — залиш competencyRefs порожнім)\n" : outcomes);
        var merger = new TextbookCandidates();
        int failed = 0;
        for (List<ParsedPage> chunk : chunks) {
            LlmResult r = call(v, TEXTBOOK_PROMPT, feature, chunk, "Виділи уроки та матеріали на цих сторінках.");
            if (Objects.isNull(r)) failed++;
            else merger.add(r.json(), pageNumbers(chunk), r.invocationId());
            chunkDone(runId, Objects.isNull(r));
        }
        return new Collected(merger.candidates(pages, refs, v.singleGrade()), failed);
    }

    /** One chunk call; null when the output stayed invalid after the gateway's retry. */
    private LlmResult call(DocumentVersionView v, String prompt, String feature, List<ParsedPage> chunk, String task) {
        var b = LlmRequest.builder()
                .purpose(prompt.equals(PROGRAM_PROMPT) ? "EXTRACT_PROGRAM" : "EXTRACT_TEXTBOOK")
                .promptName(prompt)
                .promptVersion(prompt.equals(TEXTBOOK_PROMPT) ? TEXTBOOK_VERSION : VERSION)
                .tier(ModelTier.EXTRACTION)
                .effort(Effort.MEDIUM)
                .featureContext(feature)
                .maxTokens(32000)
                .relatedEntityType("DocumentVersion")
                .relatedEntityId(v.id());
        for (ParsedPage p : chunk) {
            String text = Objects.isNull(p.text()) || p.text().isBlank()
                    ? "(на сторінці немає розпізнаного тексту)"
                    : p.text();
            String source = p.source() == PageSource.VISION ? "transcription" : "text_layer";
            b.part(ContentPart.text(PromptGuard.untrusted(
                    "document_page", "number=\"" + p.page() + "\" source=\"" + source + "\"", text)));
        }
        b.part(ContentPart.text(task));
        try {
            return ai.call(b.build());
        } catch (AiException e) {
            if (e.reason() == AiException.Reason.INVALID_OUTPUT || e.reason() == AiException.Reason.REFUSED) {
                log.warn(
                        "Chunk {}-{} of {} skipped: {}",
                        chunk.getFirst().page(),
                        chunk.getLast().page(),
                        v.id(),
                        e.getMessage());
                return null;
            }
            throw e;
        }
    }

    private Proposal proposal(UUID householdId, UUID versionId, UUID runId, int ordinal, Candidate c) {
        return Proposal.builder()
                .id(Ids.next())
                .householdId(householdId)
                .documentVersionId(versionId)
                .extractionRunId(runId)
                .proposalType(ProposalType.valueOf(c.type()))
                .ordinal(ordinal)
                .status(ProposalStatus.PENDING)
                .payload(JSON.valueToTree(c.payload()))
                .sourcePage(c.sourcePage())
                .sourceQuote(c.sourceQuote())
                .quoteVerified(c.quoteVerified())
                .confidence(
                        Objects.isNull(c.confidence())
                                ? null
                                : BigDecimal.valueOf(Math.clamp(c.confidence(), 0.0, 1.0))
                                        .setScale(3, RoundingMode.HALF_UP))
                .issues(StringList.of(c.issues()))
                .modelInvocationId(c.modelInvocationId())
                .build();
    }

    private void chunkDone(UUID runId, boolean failed) {
        log.debug("Extraction run {}: chunk done (failed={})", runId, failed);
        tx.executeWithoutResult(s -> runs.chunkDone(runId, failed ? 1 : 0));
    }

    private void finish(UUID runId, RunStatus status, int proposalsCreated, String errorCode) {
        tx.executeWithoutResult(s -> finishInTx(runId, status, proposalsCreated, errorCode));
    }

    private void finishInTx(UUID runId, RunStatus status, int proposalsCreated, String errorCode) {
        ExtractionRun run = runs.findById(runId).orElseThrow();
        run.setStatus(status);
        run.setProposalsCreated(proposalsCreated);
        run.setErrorCode(errorCode);
        run.setFinishedAt(clock.instant());
        runs.save(run);
    }

    private static String subjectName(Subject s) {
        return Objects.isNull(s) ? "не вказано" : s.getNameUk();
    }

    private static String grades(DocumentVersionView v) {
        return v.gradeFrom() == v.gradeTo() ? String.valueOf(v.gradeFrom()) : v.gradeFrom() + "–" + v.gradeTo();
    }

    static List<List<ParsedPage>> chunks(List<ParsedPage> pages, int size) {
        List<List<ParsedPage>> out = new ArrayList<>();
        for (int i = 0; i < pages.size(); i += size) out.add(pages.subList(i, Math.min(pages.size(), i + size)));
        return out;
    }

    private static List<Integer> pageNumbers(List<ParsedPage> chunk) {
        return chunk.stream().map(ParsedPage::page).toList();
    }
}
