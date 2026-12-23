package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.StudentsApi;
import ua.uateacher.contract.model.HouseholdStudentResponse;
import ua.uateacher.contract.model.StartEnrollmentRequest;
import ua.uateacher.contract.model.StudentEnrollmentResponse;
import ua.uateacher.service.HouseholdStudentService;

@RestController
@RequiredArgsConstructor
public class StudentsController implements StudentsApi {
    private final HouseholdStudentService students;

    @Override
    public List<HouseholdStudentResponse> listStudents() {
        return students.list();
    }

    @Override
    public StudentEnrollmentResponse startEnrollment(UUID id, StartEnrollmentRequest startEnrollmentRequest) {
        return students.startEnrollment(id, startEnrollmentRequest);
    }
}
