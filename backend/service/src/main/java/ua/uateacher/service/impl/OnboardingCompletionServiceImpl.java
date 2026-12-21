package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.exception;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.EnrollmentStatus;
import ua.uateacher.common.domain.OnboardingRunStatus;
import ua.uateacher.common.domain.OnboardingStep;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.HouseholdTime;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.AvailabilityStepData;
import ua.uateacher.contract.model.AvailabilityWindowData;
import ua.uateacher.contract.model.ConsentChoice;
import ua.uateacher.contract.model.ConsentsStepData;
import ua.uateacher.contract.model.OnboardingCompletedResponse;
import ua.uateacher.contract.model.StudentStepData;
import ua.uateacher.contract.model.SubjectChoice;
import ua.uateacher.contract.model.SubjectsStepData;
import ua.uateacher.messaging.producer.EnrollmentEventProducer;
import ua.uateacher.messaging.producer.EnrollmentEventProducer.Change;
import ua.uateacher.messaging.producer.ProfileEventProducer;
import ua.uateacher.persistence.jpa.entity.AvailabilityWindow;
import ua.uateacher.persistence.jpa.entity.Consent;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.OnboardingRun;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.entity.StudentProfile;
import ua.uateacher.persistence.jpa.entity.Subject;
import ua.uateacher.persistence.jpa.entity.UserAccount;
import ua.uateacher.persistence.jpa.repository.AvailabilityWindowRepository;
import ua.uateacher.persistence.jpa.repository.ConsentRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.HouseholdRepository;
import ua.uateacher.persistence.jpa.repository.OnboardingRunRepository;
import ua.uateacher.persistence.jpa.repository.StudentProfileRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.OnboardingCompletionService;
import ua.uateacher.service.support.OnboardingDrafts;
import ua.uateacher.service.support.OnboardingDrafts.StoredCredentials;
import ua.uateacher.service.support.OnboardingRuns;

/**
 * Finish of the wizard (ARCH-11 §6.2). Every step is validated again; if one fails, the new statuses are kept and
 * nothing is created. Otherwise the login, student, profile, availability, enrollments, consents, audit rows and
 * outbox events are written in <b>one</b> transaction (D-71): a failure anywhere leaves no trace.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OnboardingCompletionServiceImpl implements OnboardingCompletionService {
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final int DEFAULT_DAILY_CAP = 180;

    private final OnboardingRunRepository runs;
    private final OnboardingRuns support;
    private final UserAccountRepository accounts;
    private final StudentRepository students;
    private final StudentProfileRepository profiles;
    private final AvailabilityWindowRepository windows;
    private final EnrollmentRepository enrollments;
    private final ConsentRepository consents;
    private final SubjectRepository subjects;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final HouseholdRepository households;
    private final ProfileEventProducer profileEvents;
    private final EnrollmentEventProducer enrollmentEvents;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    private sealed interface Outcome {}

    private record Invalid(List<FieldViolation> errors) implements Outcome {}

    private record Done(OnboardingCompletedResponse response) implements Outcome {}

    @Override
    public OnboardingCompletedResponse complete(String ifMatch) {
        UUID householdId = RequestContext.householdId();
        Outcome outcome;
        try {
            outcome = tx.execute(status -> {
                OnboardingRun run = support.requireInProgress(householdId, ifMatch);
                JsonNode steps = support.revalidate(householdId, run.getSteps(), null);
                if (!OnboardingRuns.allValid(steps)) {
                    // keep the fresh statuses so the wizard can show them; nothing else is written
                    if (!steps.equals(run.getSteps())) {
                        run.setSteps(steps);
                        runs.saveAndFlush(run);
                    }
                    return new Invalid(support.errors(steps));
                }
                return new Done(create(run, steps));
            });
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("username"))
                throw exception(ErrorCode.USERNAME_TAKEN); // taken between the check and the insert
            throw e;
        }
        return switch (outcome) {
            case Invalid i -> throw exception(ErrorCode.ONBOARDING_STEPS_INVALID, i.errors());
            case Done d -> d.response();
        };
    }

    private OnboardingCompletedResponse create(OnboardingRun run, JsonNode steps) {
        UUID householdId = run.getHouseholdId();
        UUID parentId = RequestContext.actor().uuid();
        Instant now = clock.instant();
        ZoneId zone = ZoneId.of(households.findById(householdId).orElseThrow().getTimezone());
        LocalDate today = HouseholdTime.today(now, zone);

        StudentStepData s = OnboardingDrafts.data(steps, OnboardingStep.STUDENT, StudentStepData.class);
        StoredCredentials login = OnboardingDrafts.data(steps, OnboardingStep.CREDENTIALS, StoredCredentials.class);
        SubjectsStepData chosen = OnboardingDrafts.data(steps, OnboardingStep.SUBJECTS, SubjectsStepData.class);
        AvailabilityStepData schedule =
                OnboardingDrafts.data(steps, OnboardingStep.AVAILABILITY, AvailabilityStepData.class);
        ConsentsStepData granted = OnboardingDrafts.data(steps, OnboardingStep.CONSENTS, ConsentsStepData.class);

        UserAccount account = accounts.insert(UserAccount.builder()
                .id(Ids.next())
                .householdId(householdId)
                .username(login.username())
                .passwordHash(login.passwordHash())
                .role("STUDENT")
                .status("ACTIVE")
                .build());
        accounts.flush(); // the unique username is checked here, before anything else is written

        Student student = students.insert(Student.builder()
                .id(Ids.next())
                .householdId(householdId)
                .userAccountId(account.getId())
                .firstName(s.firstName())
                .lastName(s.lastName())
                .birthDate(s.birthDate())
                .currentGrade(s.currentGrade())
                .build());
        profiles.insert(StudentProfile.builder()
                .studentId(student.getId())
                .dailyLearningCapMin(Objects.requireNonNullElse(schedule.dailyLearningCapMinutes(), DEFAULT_DAILY_CAP))
                .subjectCaps(JSON.valueToTree(Objects.requireNonNullElse(schedule.subjectCaps(), Map.of())))
                .preferences(JSON.createObjectNode())
                .build());
        for (AvailabilityWindowData w : schedule.windows())
            windows.insert(AvailabilityWindow.builder()
                    .id(Ids.next())
                    .studentId(student.getId())
                    .weekday(w.weekday())
                    .startTime(LocalTime.parse(w.startTime()))
                    .endTime(LocalTime.parse(w.endTime()))
                    .kind(w.kind())
                    .build());

        List<UUID> active = new ArrayList<>();
        List<UUID> pending = new ArrayList<>();
        List<String> pendingCodes = new ArrayList<>();
        for (SubjectChoice c : chosen.subjects()) {
            Subject subject = subjects.findByCode(c.subjectCode()).orElseThrow();
            int grade = Objects.requireNonNullElse(c.grade(), s.currentGrade());
            CurriculumSubject cs = Objects.isNull(c.curriculumVersionId())
                    ? null
                    : curriculumSubjects.findEnrollable(householdId, subject.getId(), grade).stream()
                            .filter(x -> x.getCurriculumVersionId().equals(c.curriculumVersionId()))
                            .findFirst()
                            .orElseThrow();
            Enrollment e = enrollments.insert(Enrollment.builder()
                    .id(Ids.next())
                    .householdId(householdId)
                    .studentId(student.getId())
                    .subjectId(subject.getId())
                    .curriculumSubjectId(Objects.isNull(cs) ? null : cs.getId())
                    .grade(grade)
                    .academicYear(Objects.requireNonNullElse(c.academicYear(), HouseholdTime.academicYear(today)))
                    .status(Objects.isNull(cs) ? EnrollmentStatus.PENDING_CURRICULUM : EnrollmentStatus.ACTIVE)
                    .textbookDocumentId(c.textbookDocumentId())
                    .selectedByParentId(parentId)
                    .startedOn(today)
                    .build());
            if (Objects.isNull(cs)) {
                pending.add(e.getId());
                pendingCodes.add(subject.getCode());
            } else active.add(e.getId());
            enrollmentEvents.changed(
                    e.getId(),
                    0,
                    student.getId(),
                    subject.getCode(),
                    c.curriculumVersionId(),
                    grade,
                    Objects.isNull(cs) ? Change.PENDING_CREATED : Change.STARTED);
        }

        List<UUID> consentIds = new ArrayList<>();
        for (ConsentChoice c : Objects.requireNonNullElse(granted.granted(), List.<ConsentChoice>of())) {
            Consent consent = consents.insert(Consent.builder()
                    .id(Ids.next())
                    .studentId(student.getId())
                    .grantedByParentId(parentId)
                    .consentType(c.type())
                    .consentTextVersion(c.textVersion())
                    .grantedAt(now)
                    .build());
            consentIds.add(consent.getId());
            audit.record(AuditEntry.of(
                    "CONSENT_GRANTED",
                    "Consent",
                    consent.getId(),
                    Map.of("consentType", c.type().name(), "textVersion", c.textVersion())));
            profileEvents.consentGranted(student.getId(), consent.getId(), c.type(), c.textVersion());
        }

        audit.record(AuditEntry.of("STUDENT_CREATED", "Student", student.getId(), Map.of("grade", s.currentGrade())));
        audit.record(AuditEntry.of(
                "DATA_NOTICE_ACKNOWLEDGED",
                "Student",
                student.getId(),
                Map.of("textVersion", granted.dataNoticeVersion())));
        profileEvents.studentOnboarded(student.getId(), s.currentGrade(), active, pendingCodes);

        run.setStatus(OnboardingRunStatus.COMPLETED);
        run.setStudentId(student.getId());
        run.setCompletedByParentId(parentId);
        run.setCompletedAt(now);
        run.setSteps(OnboardingDrafts.empty()); // the domain tables are the source of truth from now on
        runs.saveAndFlush(run);
        audit.record(AuditEntry.of(
                "ONBOARDING_COMPLETED",
                "OnboardingRun",
                run.getId(),
                Map.of(
                        "studentId", student.getId().toString(),
                        "enrollmentIds",
                                concat(active, pending).stream()
                                        .map(UUID::toString)
                                        .toList(),
                        "consentIds", consentIds.stream().map(UUID::toString).toList())));
        log.info(
                "Onboarding run {} completed: student {}, {} active and {} pending enrollment(s), {} consent(s)",
                run.getId(),
                student.getId(),
                active.size(),
                pending.size(),
                consentIds.size());
        return new OnboardingCompletedResponse(student.getId(), active, pending);
    }

    private static List<UUID> concat(List<UUID> a, List<UUID> b) {
        List<UUID> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }
}
