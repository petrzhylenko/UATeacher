package ua.uateacher.service.impl;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.CurriculumVersionStatus;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.messaging.producer.CurriculumEventProducer;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;
import ua.uateacher.persistence.jpa.repository.CompetencyRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.CurriculumVersionRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.CurriculumActivationService;
import ua.uateacher.service.validation.CurriculumValidator;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurriculumActivationServiceImpl implements CurriculumActivationService {
    private final CurriculumVersionRepository versions;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final CompetencyRepository competencies;
    private final CurriculumSupport support;
    private final CurriculumValidator validator;
    private final AuditService audit;
    private final CurriculumEventProducer events;
    private final Clock clock;

    @Override
    @Transactional
    public void activate(UUID versionId, int expectedVersion) {
        CurriculumVersion v = support.requireDraft(versionId).version();
        validator.requireVersion(v, expectedVersion);
        List<CurriculumSubject> subjectsOfVersion = curriculumSubjects.findByCurriculumVersionId(versionId);
        validator.requireActivatable(
                subjectsOfVersion,
                subjectsOfVersion.stream().collect(Collectors.toMap(CurriculumSubject::getId, support::subjectCode)));

        for (CurriculumVersion previous :
                versions.findByCurriculumIdAndStatus(v.getCurriculumId(), CurriculumVersionStatus.ACTIVE)) {
            retire(previous, versionId);
        }
        CurriculumVersion fresh = versions.findById(versionId).orElseThrow();
        fresh.setStatus(CurriculumVersionStatus.ACTIVE);
        fresh.setActivatedAt(clock.instant());
        fresh.setActivatedByParentId(RequestContext.actor().uuid());
        CurriculumVersion activated = versions.saveAndFlush(fresh);
        competencies.setStatusForVersion(versionId, CurriculumVersionStatus.ACTIVE);
        audit.record(AuditEntry.of(
                "CURRICULUM_VERSION_ACTIVATED",
                "CurriculumVersion",
                versionId,
                Map.of("curriculumId", v.getCurriculumId().toString(), "editionLabel", v.getEditionLabel())));
        events.activated(
                versionId,
                activated.getVersion(),
                v.getCurriculumId(),
                subjectsOfVersion.stream().map(CurriculumSubject::getSubjectId).toList());
        log.info("Curriculum version {} ({}) activated", versionId, v.getEditionLabel());
    }

    private void retire(CurriculumVersion previous, UUID supersededBy) {
        previous.setStatus(CurriculumVersionStatus.RETIRED);
        CurriculumVersion saved = versions.saveAndFlush(previous);
        competencies.setStatusForVersion(previous.getId(), CurriculumVersionStatus.RETIRED);
        events.retired(previous.getId(), saved.getVersion(), supersededBy);
        log.info("Curriculum version {} retired, superseded by {}", previous.getId(), supersededBy);
    }
}
