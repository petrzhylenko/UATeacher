package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.invalid;
import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.EnrollmentStatus;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.CurriculumOption;
import ua.uateacher.contract.model.HouseholdStudentResponse;
import ua.uateacher.contract.model.StartEnrollmentRequest;
import ua.uateacher.contract.model.StudentEnrollmentResponse;
import ua.uateacher.contract.model.TextbookOption;
import ua.uateacher.messaging.producer.EnrollmentEventProducer;
import ua.uateacher.messaging.producer.EnrollmentEventProducer.Change;
import ua.uateacher.persistence.jpa.entity.CurriculumSubject;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.DocumentRepository;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.HouseholdStudentService;
import ua.uateacher.service.validation.EnrollmentValidator;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HouseholdStudentServiceImpl implements HouseholdStudentService {
    private final StudentRepository students;
    private final EnrollmentRepository enrollments;
    private final SubjectRepository subjects;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final DocumentRepository documents;
    private final EnrollmentValidator validator;
    private final EnrollmentEventProducer events;
    private final AuditService audit;

    @Override
    public List<HouseholdStudentResponse> list() {
        UUID householdId = RequestContext.householdId();
        return students.findByHouseholdIdOrderByCreatedAt(householdId).stream()
                .map(s -> new HouseholdStudentResponse(
                        s.getId(),
                        s.getFirstName(),
                        s.getCurrentGrade(),
                        enrollments.findWithSubject(s.getId()).stream()
                                .map(e -> view(e, householdId))
                                .toList()))
                .toList();
    }

    /**
     * ARCH-11 §3.3: the parent picks an ACTIVE version covering the subject and grade (and optionally a textbook);
     * the enrollment becomes ACTIVE and {@code enrollment.changed STARTED} starts the diagnostic and the rest.
     */
    @Override
    @Transactional
    public StudentEnrollmentResponse startEnrollment(UUID enrollmentId, StartEnrollmentRequest request) {
        validator.validateStart(request);
        UUID householdId = RequestContext.householdId();
        Enrollment e =
                enrollments.findByIdAndHouseholdId(enrollmentId, householdId).orElseThrow(() -> notFound("Enrollment"));
        throwIf(e.getStatus() != EnrollmentStatus.PENDING_CURRICULUM, ErrorCode.ENROLLMENT_NOT_PENDING);
        CurriculumSubject cs = curriculumSubjects.findEnrollable(householdId, e.getSubjectId(), e.getGrade()).stream()
                .filter(x -> x.getCurriculumVersionId().equals(request.curriculumVersionId()))
                .findFirst()
                .orElse(null);
        throwIf(Objects.isNull(cs), ErrorCode.CURRICULUM_VERSION_NOT_ACTIVE);
        UUID textbook = request.textbookDocumentId();
        if (Objects.nonNull(textbook)
                && documents.findTextbooks(householdId, e.getSubjectId(), e.getGrade()).stream()
                        .noneMatch(d -> d.getId().equals(textbook))) throw invalid("textbookDocumentId", "NOT_OFFERED");

        e.setCurriculumSubjectId(cs.getId());
        e.setTextbookDocumentId(textbook);
        e.setStatus(EnrollmentStatus.ACTIVE);
        e.setSelectedByParentId(RequestContext.actor().uuid());
        Enrollment saved = enrollments.saveAndFlush(e);
        String subjectCode = subjects.findById(e.getSubjectId()).orElseThrow().getCode();
        events.changed(
                saved.getId(),
                saved.getVersion(),
                saved.getStudentId(),
                subjectCode,
                request.curriculumVersionId(),
                saved.getGrade(),
                Change.STARTED);
        audit.record(AuditEntry.of(
                "ENROLLMENT_STARTED",
                "Enrollment",
                saved.getId(),
                Map.of("curriculumVersionId", request.curriculumVersionId().toString())));
        log.info("Enrollment {} started with curriculum version {}", saved.getId(), request.curriculumVersionId());
        return view(
                enrollments.findWithSubject(saved.getStudentId()).stream()
                        .filter(x -> x.getId().equals(saved.getId()))
                        .findFirst()
                        .orElseThrow(),
                householdId);
    }

    /** Pending enrollments carry what the parent can start them with ("можна розпочати"). */
    private StudentEnrollmentResponse view(Enrollment e, UUID householdId) {
        boolean pending = e.getStatus() == EnrollmentStatus.PENDING_CURRICULUM;
        List<CurriculumOption> curricula = pending
                ? curriculumSubjects.findEnrollable(householdId, e.getSubjectId(), e.getGrade()).stream()
                        .map(cs -> new CurriculumOption(
                                cs.getCurriculumVersionId(),
                                cs.getCurriculumVersion().getCurriculum().getName(),
                                cs.getCurriculumVersion().getEditionLabel()))
                        .toList()
                : List.of();
        List<TextbookOption> textbooks = pending
                ? documents.findTextbooks(householdId, e.getSubjectId(), e.getGrade()).stream()
                        .map(d -> new TextbookOption(d.getId(), d.getTitle()))
                        .toList()
                : List.of();
        return new StudentEnrollmentResponse(
                e.getId(),
                e.getSubject().getCode(),
                e.getSubject().getNameUk(),
                e.getGrade(),
                e.getStatus(),
                e.getTextbookDocumentId(),
                curricula,
                textbooks);
    }
}
