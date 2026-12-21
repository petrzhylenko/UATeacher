package ua.uateacher.api.controller;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.OnboardingApi;
import ua.uateacher.contract.model.AvailabilityStepData;
import ua.uateacher.contract.model.ConsentCatalogResponse;
import ua.uateacher.contract.model.ConsentsStepData;
import ua.uateacher.contract.model.CredentialsStepRequest;
import ua.uateacher.contract.model.OnboardingCompletedResponse;
import ua.uateacher.contract.model.OnboardingRunResponse;
import ua.uateacher.contract.model.StudentStepData;
import ua.uateacher.contract.model.SubjectOptionResponse;
import ua.uateacher.contract.model.SubjectsStepData;
import ua.uateacher.contract.model.UsernameSuggestionResponse;
import ua.uateacher.service.OnboardingCompletionService;
import ua.uateacher.service.OnboardingOptionsService;
import ua.uateacher.service.OnboardingService;

/** Student onboarding wizard, app part (S-02.5, ARCH-11). */
@RestController
@RequiredArgsConstructor
public class OnboardingController implements OnboardingApi {
    private final OnboardingService onboarding;
    private final OnboardingCompletionService completion;
    private final OnboardingOptionsService options;

    @Override
    public OnboardingRunResponse getOnboarding() {
        return onboarding.current();
    }

    @Override
    public void discardOnboarding(String ifMatch) {
        onboarding.discard(ifMatch);
    }

    @Override
    public OnboardingRunResponse saveOnboardingStudent(String ifMatch, StudentStepData body) {
        return onboarding.saveStudent(ifMatch, body);
    }

    @Override
    public OnboardingRunResponse saveOnboardingCredentials(String ifMatch, CredentialsStepRequest body) {
        return onboarding.saveCredentials(ifMatch, body);
    }

    @Override
    public OnboardingRunResponse saveOnboardingSubjects(String ifMatch, SubjectsStepData body) {
        return onboarding.saveSubjects(ifMatch, body);
    }

    @Override
    public OnboardingRunResponse saveOnboardingAvailability(String ifMatch, AvailabilityStepData body) {
        return onboarding.saveAvailability(ifMatch, body);
    }

    @Override
    public OnboardingRunResponse saveOnboardingConsents(String ifMatch, ConsentsStepData body) {
        return onboarding.saveConsents(ifMatch, body);
    }

    @Override
    public OnboardingCompletedResponse completeOnboarding(String ifMatch) {
        return completion.complete(ifMatch);
    }

    @Override
    public UsernameSuggestionResponse suggestUsername(String firstName) {
        return options.suggestUsername(firstName);
    }

    @Override
    public List<SubjectOptionResponse> listOnboardingSubjectOptions(Integer grade) {
        return options.subjectOptions(grade);
    }

    @Override
    public ConsentCatalogResponse getConsentCatalog() {
        return options.consentCatalog();
    }
}
