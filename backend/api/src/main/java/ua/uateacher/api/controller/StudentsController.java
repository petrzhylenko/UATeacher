package ua.uateacher.api.controller;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.StudentsApi;
import ua.uateacher.contract.model.HouseholdStudentResponse;
import ua.uateacher.service.HouseholdStudentService;

@RestController
@RequiredArgsConstructor
public class StudentsController implements StudentsApi {
    private final HouseholdStudentService students;

    @Override
    public List<HouseholdStudentResponse> listStudents() {
        return students.list();
    }
}
