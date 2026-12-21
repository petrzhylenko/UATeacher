package ua.uateacher.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.student.api.StudentApi;
import ua.uateacher.contract.student.model.StudentMeResponse;
import ua.uateacher.service.StudentService;

@RestController
@RequiredArgsConstructor
public class StudentController implements StudentApi {
    private final StudentService students;

    @Override
    public StudentMeResponse getStudentMe() {
        return students.me();
    }
}
