package ua.uateacher.service.support;

import static ua.uateacher.common.exception.ExceptionUtils.exception;
import static ua.uateacher.common.exception.ExceptionUtils.stale;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import ua.uateacher.common.domain.OnboardingRunStatus;
import ua.uateacher.common.domain.OnboardingStep;
import ua.uateacher.common.domain.OnboardingStepStatus;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.contract.model.AvailabilityStepData;
import ua.uateacher.contract.model.AvailabilityStepState;
import ua.uateacher.contract.model.ConsentsStepData;
import ua.uateacher.contract.model.ConsentsStepState;
import ua.uateacher.contract.model.CredentialsStepData;
import ua.uateacher.contract.model.CredentialsStepState;
import ua.uateacher.contract.model.OnboardingAction;
import ua.uateacher.contract.model.OnboardingRunResponse;
import ua.uateacher.contract.model.OnboardingSteps;
import ua.uateacher.contract.model.StudentStepData;
import ua.uateacher.contract.model.StudentStepState;
import ua.uateacher.contract.model.SubjectsStepData;
import ua.uateacher.contract.model.SubjectsStepState;
import ua.uateacher.persistence.jpa.entity.OnboardingRun;
import ua.uateacher.persistence.jpa.repository.OnboardingRunRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.support.OnboardingDrafts.Draft;
import ua.uateacher.service.support.OnboardingDrafts.StoredCredentials;
import ua.uateacher.service.validation.OnboardingValidator;

/** What the onboarding services share: finding the run, its version check, re-validation and the response. */
@Component
@RequiredArgsConstructor
public class OnboardingRuns {
    private final OnboardingRunRepository runs;
    private final StudentRepository students;
    private final OnboardingValidator validator;

    /** The household's run in progress, checked against the version the parent read. */
    public OnboardingRun requireInProgress(UUID householdId, String ifMatch) {
        if (students.existsByHouseholdId(householdId)) throw exception(ErrorCode.ONBOARDING_NOT_AVAILABLE);
        OnboardingRun run = runs.findByHouseholdIdAndStatus(householdId, OnboardingRunStatus.IN_PROGRESS)
                .orElseThrow(() -> exception(ErrorCode.ONBOARDING_NOT_IN_PROGRESS));
        if (version(ifMatch) != run.getVersion()) throw stale();
        return run;
    }

    /** {@code "3"}, {@code W/"3"} or {@code 3} → 3. */
    static int version(String ifMatch) {
        if (!StringUtils.hasText(ifMatch)) throw exception(ErrorCode.PRECONDITION_REQUIRED);
        String v = ifMatch.trim().replaceFirst("^W/", "").replace("\"", "");
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw exception(ErrorCode.PRECONDITION_REQUIRED);
        }
    }

    /** The errors of a saved draft under today's data (usernames taken, curricula retired, …). */
    public List<FieldViolation> validate(UUID householdId, JsonNode steps, OnboardingStep step) {
        return switch (step) {
            case STUDENT -> validator.student(OnboardingDrafts.data(steps, step, StudentStepData.class));
            case CREDENTIALS -> {
                StoredCredentials c = OnboardingDrafts.data(steps, step, StoredCredentials.class);
                yield validator.credentials(c.username(), null, Objects.nonNull(c.passwordHash()));
            }
            case SUBJECTS ->
                validator.subjects(
                        householdId, OnboardingDrafts.data(steps, step, SubjectsStepData.class), currentGrade(steps));
            case AVAILABILITY -> validator.availability(OnboardingDrafts.data(steps, step, AvailabilityStepData.class));
            case CONSENTS -> validator.consents(OnboardingDrafts.data(steps, step, ConsentsStepData.class));
        };
    }

    /** Re-validates every saved step except {@code skip}; returns the steps with fresh statuses. */
    public JsonNode revalidate(UUID householdId, JsonNode steps, OnboardingStep skip) {
        JsonNode result = steps;
        for (OnboardingStep step : OnboardingStep.values()) {
            if (step == skip || !OnboardingDrafts.get(result, step).saved()) continue;
            result = OnboardingDrafts.revalidated(result, step, validate(householdId, result, step));
        }
        return result;
    }

    /** All errors of the run as {@code steps.<STEP>.<field>}; a step never saved counts as REQUIRED. */
    public List<FieldViolation> errors(JsonNode steps) {
        List<FieldViolation> all = new ArrayList<>();
        for (OnboardingStep step : OnboardingStep.values()) {
            Draft d = OnboardingDrafts.get(steps, step);
            if (!d.saved()) all.add(new FieldViolation("steps." + step.name(), "REQUIRED"));
            else
                d.errors()
                        .forEach(e -> all.add(
                                new FieldViolation("steps." + step.name() + "." + e.field(), e.code(), e.params())));
        }
        return all;
    }

    /** The grade from step 1 if it is usable, for the subject rules. */
    public Integer currentGrade(JsonNode steps) {
        StudentStepData s = OnboardingDrafts.data(steps, OnboardingStep.STUDENT, StudentStepData.class);
        if (Objects.isNull(s) || Objects.isNull(s.currentGrade())) return null;
        int g = s.currentGrade();
        return g >= OnboardingValidator.MIN_GRADE && g <= OnboardingValidator.MAX_GRADE ? g : null;
    }

    public static boolean allValid(JsonNode steps) {
        return Arrays.stream(OnboardingStep.values())
                .allMatch(s -> OnboardingDrafts.get(steps, s).status() == OnboardingStepStatus.VALID);
    }

    public OnboardingRunResponse toResponse(OnboardingRun run) {
        JsonNode steps = run.getSteps();
        boolean open = run.getStatus() == OnboardingRunStatus.IN_PROGRESS;
        List<OnboardingAction> actions = new ArrayList<>();
        if (open) {
            actions.add(OnboardingAction.SAVE);
            if (allValid(steps)) actions.add(OnboardingAction.COMPLETE);
            actions.add(OnboardingAction.DISCARD);
        }
        Draft student = OnboardingDrafts.get(steps, OnboardingStep.STUDENT);
        Draft credentials = OnboardingDrafts.get(steps, OnboardingStep.CREDENTIALS);
        Draft subjects = OnboardingDrafts.get(steps, OnboardingStep.SUBJECTS);
        Draft availability = OnboardingDrafts.get(steps, OnboardingStep.AVAILABILITY);
        Draft consents = OnboardingDrafts.get(steps, OnboardingStep.CONSENTS);
        StoredCredentials stored = OnboardingDrafts.data(steps, OnboardingStep.CREDENTIALS, StoredCredentials.class);
        return new OnboardingRunResponse(
                run.getId(),
                run.getStatus(),
                run.getVersion(),
                new OnboardingSteps(
                        new StudentStepState(
                                student.status(),
                                errors(student),
                                student.savedAt(),
                                OnboardingDrafts.data(steps, OnboardingStep.STUDENT, StudentStepData.class)),
                        new CredentialsStepState(
                                credentials.status(),
                                errors(credentials),
                                credentials.savedAt(),
                                // never the hash: only whether a password is set
                                Objects.isNull(stored)
                                        ? null
                                        : new CredentialsStepData(
                                                stored.username(), Objects.nonNull(stored.passwordHash()))),
                        new SubjectsStepState(
                                subjects.status(),
                                errors(subjects),
                                subjects.savedAt(),
                                OnboardingDrafts.data(steps, OnboardingStep.SUBJECTS, SubjectsStepData.class)),
                        new AvailabilityStepState(
                                availability.status(),
                                errors(availability),
                                availability.savedAt(),
                                OnboardingDrafts.data(steps, OnboardingStep.AVAILABILITY, AvailabilityStepData.class)),
                        new ConsentsStepState(
                                consents.status(),
                                errors(consents),
                                consents.savedAt(),
                                OnboardingDrafts.data(steps, OnboardingStep.CONSENTS, ConsentsStepData.class))),
                actions,
                run.getStartedAt());
    }

    private static List<ua.uateacher.contract.model.FieldViolation> errors(Draft d) {
        return d.errors().stream()
                .map(e -> new ua.uateacher.contract.model.FieldViolation(
                        e.field(), e.code(), Objects.isNull(e.params()) ? Map.of() : Map.copyOf(e.params())))
                .toList();
    }
}
