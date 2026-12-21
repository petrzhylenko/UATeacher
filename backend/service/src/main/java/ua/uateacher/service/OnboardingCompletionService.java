package ua.uateacher.service;

import ua.uateacher.contract.model.OnboardingCompletedResponse;

/** Finish of the onboarding wizard (ARCH-11 §6.2): everything is created in one transaction, or nothing (D-71). */
public interface OnboardingCompletionService {
    OnboardingCompletedResponse complete(String ifMatch);
}
