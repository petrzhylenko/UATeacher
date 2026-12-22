package ua.uateacher.service.impl;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.EnrollmentStatus;
import ua.uateacher.contract.model.HouseholdStudentResponse;
import ua.uateacher.contract.model.StudentEnrollmentResponse;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.HouseholdStudentService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HouseholdStudentServiceImpl implements HouseholdStudentService {
    private final StudentRepository students;
    private final EnrollmentRepository enrollments;

    @Override
    public List<HouseholdStudentResponse> list() {
        return students.findByHouseholdIdOrderByCreatedAt(RequestContext.householdId()).stream()
                .map(s -> new HouseholdStudentResponse(
                        s.getId(),
                        s.getFirstName(),
                        s.getCurrentGrade(),
                        enrollments.findWithSubject(s.getId()).stream()
                                .map(e -> new StudentEnrollmentResponse(
                                        e.getId(),
                                        e.getSubject().getCode(),
                                        e.getSubject().getNameUk(),
                                        e.getGrade(),
                                        EnrollmentStatus.valueOf(e.getStatus().name()),
                                        e.getTextbookDocumentId()))
                                .toList()))
                .toList();
    }
}
