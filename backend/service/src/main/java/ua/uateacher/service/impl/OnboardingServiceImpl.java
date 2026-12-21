package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.exception;

import java.time.Clock;
import java.time.Instant;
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
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.OnboardingRunStatus;
import ua.uateacher.common.domain.OnboardingStep;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.AvailabilityStepData;
import ua.uateacher.contract.model.ConsentsStepData;
import ua.uateacher.contract.model.CredentialsStepRequest;
import ua.uateacher.contract.model.OnboardingRunResponse;
import ua.uateacher.contract.model.StudentStepData;
import ua.uateacher.contract.model.SubjectsStepData;
import ua.uateacher.persistence.jpa.entity.OnboardingRun;
import ua.uateacher.persistence.jpa.repository.OnboardingRunRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.OnboardingService;
import ua.uateacher.service.security.PasswordHashing;
import ua.uateacher.service.support.OnboardingDrafts;
import ua.uateacher.service.support.OnboardingDrafts.StoredCredentials;
import ua.uateacher.service.support.OnboardingRuns;
import ua.uateacher.service.validation.OnboardingValidator;

@Service
@RequiredArgsConstructor
@Slf4j
public class OnboardingServiceImpl implements OnboardingService {
    private static final String ENTITY = "OnboardingRun";

    private final OnboardingRunRepository runs;
    private final StudentRepository students;
    private final OnboardingRuns support;
    private final OnboardingValidator validator;
    private final PasswordHashing passwords;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Override
    public OnboardingRunResponse current() {
        UUID householdId = RequestContext.householdId();
        try {
            return tx.execute(status -> support.toResponse(findOrStart(householdId)));
        } catch (DataIntegrityViolationException e) {
            // another request started the run at the same moment: the unique index kept one, read it (§8.1)
            log.debug("Onboarding run of household {} was started concurrently", householdId);
            return tx.execute(status ->
                    support.toResponse(runs.findByHouseholdIdAndStatus(householdId, OnboardingRunStatus.IN_PROGRESS)
                            .orElseThrow(() -> exception(ErrorCode.ONBOARDING_NOT_IN_PROGRESS))));
        }
    }

    private OnboardingRun findOrStart(UUID householdId) {
        if (students.existsByHouseholdId(householdId)) throw exception(ErrorCode.ONBOARDING_NOT_AVAILABLE);
        return runs.findByHouseholdIdAndStatus(householdId, OnboardingRunStatus.IN_PROGRESS)
                .orElseGet(() -> {
                    OnboardingRun run = runs.insert(OnboardingRun.builder()
                            .id(Ids.next())
                            .householdId(householdId)
                            .status(OnboardingRunStatus.IN_PROGRESS)
                            .steps(OnboardingDrafts.empty())
                            .startedByParentId(RequestContext.actor().uuid())
                            .startedAt(clock.instant())
                            .build());
                    runs.flush();
                    audit.record(AuditEntry.of("ONBOARDING_STARTED", ENTITY, run.getId(), Map.of()));
                    log.info("Onboarding run {} started", run.getId());
                    return run;
                });
    }

    @Override
    public OnboardingRunResponse saveStudent(String ifMatch, StudentStepData data) {
        StudentStepData normalized = new StudentStepData(
                OnboardingValidator.normalizeName(data.firstName()),
                OnboardingValidator.normalizeName(data.lastName()),
                data.birthDate(),
                data.currentGrade());
        return save(ifMatch, OnboardingStep.STUDENT, run -> new Evaluated(normalized, validator.student(normalized)));
    }

    @Override
    public OnboardingRunResponse saveCredentials(String ifMatch, CredentialsStepRequest data) {
        String username =
                Objects.isNull(data.username()) ? null : data.username().trim().toLowerCase();
        return save(ifMatch, OnboardingStep.CREDENTIALS, run -> {
            StoredCredentials stored =
                    OnboardingDrafts.data(run.getSteps(), OnboardingStep.CREDENTIALS, StoredCredentials.class);
            String keptHash = Objects.isNull(stored) ? null : stored.passwordHash();
            List<FieldViolation> errors = validator.credentials(username, data.password(), Objects.nonNull(keptHash));
            // hash only an acceptable password; the plain text is never stored (D-75)
            boolean passwordOk = Objects.nonNull(data.password())
                    && errors.stream().noneMatch(e -> e.field().equals("password"));
            String hash =
                    passwordOk ? passwords.hash(data.password()) : Objects.isNull(data.password()) ? keptHash : null;
            return new Evaluated(new StoredCredentials(username, hash), errors);
        });
    }

    @Override
    public OnboardingRunResponse saveSubjects(String ifMatch, SubjectsStepData data) {
        return save(
                ifMatch,
                OnboardingStep.SUBJECTS,
                run -> new Evaluated(
                        data, validator.subjects(run.getHouseholdId(), data, support.currentGrade(run.getSteps()))));
    }

    @Override
    public OnboardingRunResponse saveAvailability(String ifMatch, AvailabilityStepData data) {
        return save(ifMatch, OnboardingStep.AVAILABILITY, run -> new Evaluated(data, validator.availability(data)));
    }

    @Override
    public OnboardingRunResponse saveConsents(String ifMatch, ConsentsStepData data) {
        return save(ifMatch, OnboardingStep.CONSENTS, run -> new Evaluated(data, validator.consents(data)));
    }

    @Override
    public void discard(String ifMatch) {
        UUID householdId = RequestContext.householdId();
        tx.executeWithoutResult(status -> {
            OnboardingRun run = support.requireInProgress(householdId, ifMatch);
            run.setStatus(OnboardingRunStatus.DISCARDED);
            run.setSteps(OnboardingDrafts.empty()); // the password hash goes with the drafts (§4.1)
            run.setDiscardedAt(clock.instant());
            runs.saveAndFlush(run);
            audit.record(AuditEntry.of("ONBOARDING_DISCARDED", ENTITY, run.getId(), Map.of()));
            log.info("Onboarding run {} discarded", run.getId());
        });
    }

    private interface Evaluation {
        Evaluated evaluate(OnboardingRun run);
    }

    private record Evaluated(Object data, List<FieldViolation> errors) {}

    /**
     * Stores the step's draft with its status (invalid drafts are kept, D-76), then re-validates the other saved
     * steps, which may depend on it (the grade of step 1 bounds the subjects' grades).
     */
    private OnboardingRunResponse save(String ifMatch, OnboardingStep step, Evaluation evaluation) {
        UUID householdId = RequestContext.householdId();
        UUID parentId = RequestContext.actor().uuid();
        return tx.execute(status -> {
            OnboardingRun run = support.requireInProgress(householdId, ifMatch);
            Evaluated e = evaluation.evaluate(run);
            Instant now = clock.instant();
            JsonNode steps = OnboardingDrafts.put(run.getSteps(), step, e.data(), e.errors(), now, parentId);
            run.setSteps(support.revalidate(householdId, steps, step));
            runs.saveAndFlush(run);
            String result = e.errors().isEmpty() ? "VALID" : "INVALID";
            // step key and status only, never field values (ARCH-11 §5.3)
            audit.record(AuditEntry.of(
                    "ONBOARDING_STEP_SAVED", ENTITY, run.getId(), Map.of("step", step.name(), "status", result)));
            log.info("Onboarding run {}: step {} saved as {}", run.getId(), step, result);
            log.debug("Onboarding run {}: step {} errors {}", run.getId(), step, e.errors());
            return support.toResponse(run);
        });
    }
}
