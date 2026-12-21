package ua.uateacher.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.api.security.LoginFlow;
import ua.uateacher.contract.student.api.StudentAuthApi;
import ua.uateacher.contract.student.model.StudentLoginRequest;
import ua.uateacher.contract.student.model.StudentMeResponse;

/** Student login on the student connector (ARCH-06 §4.1). */
@RestController
@RequiredArgsConstructor
public class StudentAuthController implements StudentAuthApi {
    private final LoginFlow login;

    @Override
    public StudentMeResponse studentLogin(StudentLoginRequest body) {
        return login.student(body.username(), body.password());
    }

    @Override
    public void studentLogout() {
        login.logout();
    }
}
