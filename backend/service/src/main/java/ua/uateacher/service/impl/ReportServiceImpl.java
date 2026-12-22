package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.NotificationType;
import ua.uateacher.common.domain.ReportStatus;
import ua.uateacher.common.domain.ReportType;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.DailyReportFacts;
import ua.uateacher.contract.model.DailyReportFactsCoverageBehindInner;
import ua.uateacher.contract.model.DailyReportFactsGradesInner;
import ua.uateacher.contract.model.DailyReportFactsNewGapsInner;
import ua.uateacher.contract.model.ReportResponse;
import ua.uateacher.contract.model.ReportSummaryResponse;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.Effort;
import ua.uateacher.integration.llm.LlmRequest;
import ua.uateacher.integration.llm.LlmResult;
import ua.uateacher.integration.llm.ModelTier;
import ua.uateacher.integration.llm.PromptGuard;
import ua.uateacher.persistence.jpa.entity.Household;
import ua.uateacher.persistence.jpa.entity.Report;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.repository.AuditLogRepository;
import ua.uateacher.persistence.jpa.repository.HouseholdRepository;
import ua.uateacher.persistence.jpa.repository.ReportFactsRepository;
import ua.uateacher.persistence.jpa.repository.ReportRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.AiGateway;
import ua.uateacher.service.NotificationService;
import ua.uateacher.service.ReportService;
import ua.uateacher.service.config.properties.ReportProperties;
import ua.uateacher.service.support.ParentTexts;

/**
 * Daily report (S-18.2): the facts are read from Postgres and stored as the report's truth; the parent assistant agent
 * may add two or three sentences over those facts (no names, facts as delimited data), and the report goes out without
 * them when the model fails. One report per student and day ({@code UNIQUE (student_id, report_type, period_from)}).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportServiceImpl implements ReportService {
    static final String PROMPT = "daily-report-narrative";
    static final String PROMPT_VERSION = "v1";
    static final int ATTEMPT_CAP_MINUTES = 90;
    static final int NARRATIVE_MAX = 600;
    private static final JsonMapper JSON = JsonMapper.shared();

    private final ReportRepository reports;
    private final ReportFactsRepository factsQuery;
    private final HouseholdRepository households;
    private final StudentRepository students;
    private final AuditLogRepository auditLog;
    private final AiGateway ai;
    private final NotificationService notifications;
    private final ReportProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Override
    public int runDue(Instant now) {
        int built = 0;
        for (Household h : households.findAll()) {
            ZonedDateTime local = now.atZone(zone(h));
            if (local.getHour() != props.hour()) continue;
            for (Student s : students.findByHouseholdIdOrderByCreatedAt(h.getId())) {
                try {
                    RequestContext.runAs(
                            new RequestContext.Context(Actor.system("reports"), h.getId(), Ids.next()),
                            () -> buildDaily(s.getId(), local.toLocalDate()));
                    built++;
                } catch (RuntimeException e) {
                    log.error("Daily report failed for student {}", s.getId(), e);
                }
            }
        }
        return built;
    }

    @Override
    public ReportResponse buildDaily(UUID studentId, LocalDate date) {
        UUID householdId = RequestContext.householdId();
        Household household = households.findById(householdId).orElseThrow();
        Student student =
                students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        ZoneId zone = zone(household);
        Instant from = date.atStartOfDay(zone).toInstant();
        Instant end = date.plusDays(1).atStartOfDay(zone).toInstant();
        Instant now = clock.instant();
        Instant to = now.isBefore(end) && now.isAfter(from) ? now : end;

        Optional<Report> existing =
                reports.findByStudentIdAndReportTypeAndPeriodFrom(studentId, ReportType.DAILY, from);
        if (existing.isPresent()) return view(existing.get(), student);

        DailyReportFacts facts = tx.execute(t -> facts(householdId, studentId, date, from, to));
        Narrative narrative = props.narrativeOn() ? narrative(facts, studentId) : Narrative.NONE;
        try {
            Report report = tx.execute(t -> store(householdId, student, from, to, facts, narrative));
            return view(Objects.requireNonNull(report), student);
        } catch (DataIntegrityViolationException e) {
            log.info("Daily report of student {} for {} was built concurrently", studentId, date);
            return view(
                    reports.findByStudentIdAndReportTypeAndPeriodFrom(studentId, ReportType.DAILY, from)
                            .orElseThrow(),
                    student);
        }
    }

    DailyReportFacts facts(UUID householdId, UUID studentId, LocalDate date, Instant from, Instant to) {
        var attempts = factsQuery.attempts(studentId, from, to, ATTEMPT_CAP_MINUTES);
        return new DailyReportFacts(
                date,
                attempts.minutes(),
                attempts.count(),
                factsQuery.tasksDone(studentId, from, to),
                factsQuery.grades(studentId, from, to).stream()
                        .map(g -> new DailyReportFactsGradesInner(
                                g.subjectName(), g.taskTitle(), g.grade12(), g.outcome()))
                        .toList(),
                factsQuery.newGaps(studentId, from, to).stream()
                        .map(c -> new DailyReportFactsNewGapsInner(c.code(), c.statement()))
                        .toList(),
                factsQuery.overdueTasks(studentId, to),
                factsQuery.coverageBehind(studentId).stream()
                        .map(c -> new DailyReportFactsCoverageBehindInner(
                                c.subjectName(), c.coveragePercent(), c.yearPercent()))
                        .toList(),
                factsQuery.overridesGranted(studentId, from, to).stream()
                        .map(c -> new DailyReportFactsNewGapsInner(c.code(), c.statement()))
                        .toList(),
                auditLog.lastHash(householdId).orElse(null));
    }

    private record Narrative(String text, String ref, String failure) {
        static final Narrative NONE = new Narrative(null, null, null);
    }

    /** Two or three sentences over the facts; no names reach the model, and a failure only drops the section. */
    private Narrative narrative(DailyReportFacts facts, UUID studentId) {
        try {
            var forModel = new DailyReportFacts(
                    facts.date(),
                    facts.learningMinutes(),
                    facts.attemptsSubmitted(),
                    facts.tasksDone(),
                    facts.grades(),
                    facts.newGaps(),
                    facts.overdueTasks(),
                    facts.coverageBehind(),
                    facts.overridesGranted(),
                    null);
            LlmResult r = ai.call(LlmRequest.builder()
                    .purpose("REPORT_NARRATIVE")
                    .promptName(PROMPT)
                    .promptVersion(PROMPT_VERSION)
                    .tier(ModelTier.LIGHT)
                    .effort(Effort.LOW)
                    .featureContext("Щоденний звіт для батьків учня початкової школи.\n")
                    .maxTokens(800)
                    .relatedEntityType("Student")
                    .relatedEntityId(studentId)
                    .part(ContentPart.text(
                            PromptGuard.untrusted("report_facts", "", JSON.writeValueAsString(forModel))))
                    .part(ContentPart.text("Напиши короткий підсумок дня для батьків."))
                    .build());
            String text = clean(r.text());
            if (!StringUtils.hasText(text))
                return new Narrative(null, r.invocationId().toString(), "EMPTY");
            return new Narrative(text, r.invocationId().toString(), null);
        } catch (RuntimeException e) {
            log.warn("Report narrative not written for student {}: {}", studentId, e.getMessage());
            return new Narrative(null, null, e.getClass().getSimpleName());
        }
    }

    /** Plain text, one paragraph, bounded. */
    static String clean(String text) {
        if (!StringUtils.hasText(text)) return null;
        String t = text.replaceAll("[*_`#>\\[\\]]", "").replaceAll("\\s+", " ").strip();
        return t.length() <= NARRATIVE_MAX ? t : t.substring(0, NARRATIVE_MAX - 1) + "…";
    }

    private Report store(
            UUID householdId, Student student, Instant from, Instant to, DailyReportFacts facts, Narrative n) {
        Report report = reports.saveAndFlush(Report.builder()
                .id(Ids.next())
                .householdId(householdId)
                .studentId(student.getId())
                .reportType(ReportType.DAILY)
                .periodFrom(from)
                .periodTo(to)
                .facts(JSON.valueToTree(facts))
                .narrativeUk(n.text())
                .narrativeRef(n.ref())
                .narrativeFailure(n.failure())
                .status(ReportStatus.READY)
                .createdAt(clock.instant())
                .build());
        int queued = notifications.notifyHousehold(
                householdId,
                NotificationType.DAILY_REPORT,
                report.getId().toString(),
                Map.of("reportId", report.getId().toString()),
                ParentTexts.dailyReport(student.getFirstName(), facts, n.text()),
                null);
        if (queued > 0) report.setStatus(ReportStatus.SENT);
        log.info("Daily report {} built for student {} ({} message(s))", report.getId(), student.getId(), queued);
        return reports.saveAndFlush(report);
    }

    // ------------------------------------------------------------------ console

    @Override
    @Transactional(readOnly = true)
    public List<ReportSummaryResponse> list(Integer limit) {
        UUID householdId = RequestContext.householdId();
        return reports
                .findByHouseholdIdOrderByCreatedAtDesc(householdId, Limit.of(Objects.requireNonNullElse(limit, 30)))
                .stream()
                .map(r -> summary(
                        r,
                        students.findById(r.getStudentId())
                                .map(Student::getFirstName)
                                .orElse("")))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ReportResponse get(UUID reportId) {
        Report r = reports.findByIdAndHouseholdId(reportId, RequestContext.householdId())
                .orElseThrow(() -> notFound("Report"));
        return view(r, students.findById(r.getStudentId()).orElseThrow());
    }

    private ReportResponse view(Report r, Student student) {
        DailyReportFacts facts = JSON.treeToValue(r.getFacts(), DailyReportFacts.class);
        return new ReportResponse(
                summary(r, student.getFirstName()),
                facts,
                r.getNarrativeUk(),
                ParentTexts.dailyReport(student.getFirstName(), facts, r.getNarrativeUk()));
    }

    private static ReportSummaryResponse summary(Report r, String firstName) {
        return new ReportSummaryResponse(
                r.getId(),
                r.getStudentId(),
                firstName,
                r.getReportType(),
                r.getPeriodFrom(),
                r.getPeriodTo(),
                r.getStatus(),
                r.getCreatedAt());
    }

    private static ZoneId zone(Household h) {
        try {
            return ZoneId.of(Objects.requireNonNullElse(h.getTimezone(), "Europe/Kyiv"));
        } catch (RuntimeException e) {
            return ZoneId.of("Europe/Kyiv");
        }
    }
}
