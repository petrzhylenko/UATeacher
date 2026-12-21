package ua.uateacher.service;

import java.util.List;
import ua.uateacher.contract.model.ConsentCatalogResponse;
import ua.uateacher.contract.model.SubjectOptionResponse;
import ua.uateacher.contract.model.UsernameSuggestionResponse;

/** Read-only helpers of the wizard's forms. */
public interface OnboardingOptionsService {
    UsernameSuggestionResponse suggestUsername(String firstName);

    List<SubjectOptionResponse> subjectOptions(int grade);

    ConsentCatalogResponse consentCatalog();
}
