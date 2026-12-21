package ua.uateacher.service;

import ua.uateacher.contract.model.AvailabilityStepData;
import ua.uateacher.contract.model.ConsentsStepData;
import ua.uateacher.contract.model.CredentialsStepRequest;
import ua.uateacher.contract.model.OnboardingRunResponse;
import ua.uateacher.contract.model.StudentStepData;
import ua.uateacher.contract.model.SubjectsStepData;

/**
 * The onboarding wizard's drafts (S-02.5, ARCH-11): one run per household while it has no student. Saves accept
 * invalid data and mark the step INVALID (D-76). {@code ifMatch} is the run version the parent read (§8.1).
 */
public interface OnboardingService {
    /** The run in progress, started on the first call; ONBOARDING_NOT_AVAILABLE once a student exists. */
    OnboardingRunResponse current();

    OnboardingRunResponse saveStudent(String ifMatch, StudentStepData data);

    OnboardingRunResponse saveCredentials(String ifMatch, CredentialsStepRequest data);

    OnboardingRunResponse saveSubjects(String ifMatch, SubjectsStepData data);

    OnboardingRunResponse saveAvailability(String ifMatch, AvailabilityStepData data);

    OnboardingRunResponse saveConsents(String ifMatch, ConsentsStepData data);

    /** Ends the run and deletes its drafts (the password hash with them). */
    void discard(String ifMatch);
}
