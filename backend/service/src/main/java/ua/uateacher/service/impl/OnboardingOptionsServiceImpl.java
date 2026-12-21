package ua.uateacher.service.impl;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Transliteration;
import ua.uateacher.contract.model.ConsentCatalogResponse;
import ua.uateacher.contract.model.ConsentInfo;
import ua.uateacher.contract.model.CurriculumOption;
import ua.uateacher.contract.model.SubjectOptionResponse;
import ua.uateacher.contract.model.TextbookOption;
import ua.uateacher.contract.model.UsernameSuggestionResponse;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.DocumentRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.OnboardingOptionsService;
import ua.uateacher.service.support.ConsentCatalog;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OnboardingOptionsServiceImpl implements OnboardingOptionsService {
    private static final int MAX_USERNAME = 32;

    private final UserAccountRepository accounts;
    private final SubjectRepository subjects;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final DocumentRepository documents;
    private final ConsentCatalog consents;

    /** "Олеся" → {@code olesia}; when taken, the first free {@code olesia2}, {@code olesia3}, … */
    @Override
    public UsernameSuggestionResponse suggestUsername(String firstName) {
        String base = Transliteration.toLatin(firstName).replaceAll("[^a-z0-9]", "");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) base = "student" + base;
        if (base.length() < 3) base = base + "student".substring(0, 3 - base.length());
        base = base.substring(0, Math.min(base.length(), MAX_USERNAME - 2));
        for (int n = 1; n < 100; n++) {
            String candidate = n == 1 ? base : base + n;
            if (!accounts.existsByUsername(candidate)) return new UsernameSuggestionResponse(candidate, true);
        }
        return new UsernameSuggestionResponse(base, false);
    }

    @Override
    public List<SubjectOptionResponse> subjectOptions(int grade) {
        UUID householdId = RequestContext.householdId();
        return subjects.findAllByOrderByNameUk().stream()
                .map(s -> new SubjectOptionResponse(
                        s.getCode(),
                        s.getNameUk(),
                        curriculumSubjects.findEnrollable(householdId, s.getId(), grade).stream()
                                .map(cs -> new CurriculumOption(
                                        cs.getCurriculumVersionId(),
                                        cs.getCurriculumVersion()
                                                .getCurriculum()
                                                .getName(),
                                        cs.getCurriculumVersion().getEditionLabel()))
                                .toList(),
                        documents.findTextbooks(householdId, s.getId(), grade).stream()
                                .map(d -> new TextbookOption(d.getId(), d.getTitle()))
                                .toList()))
                .toList();
    }

    @Override
    public ConsentCatalogResponse consentCatalog() {
        return new ConsentCatalogResponse(
                consents.types().stream()
                        .map(t -> new ConsentInfo(t, consents.textVersion(t), consents.neededFrom(t)))
                        .toList(),
                consents.dataNoticeVersion());
    }
}
