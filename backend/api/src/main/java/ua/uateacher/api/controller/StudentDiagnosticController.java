package ua.uateacher.api.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.student.api.StudentDiagnosticsApi;
import ua.uateacher.contract.student.model.DiagnosticAnswerRequest;
import ua.uateacher.contract.student.model.DiagnosticCurrentResponse;
import ua.uateacher.contract.student.model.DiagnosticSelfReportRequest;
import ua.uateacher.contract.student.model.StudentDiagnosticSession;
import ua.uateacher.service.DiagnosticService;

/** The student's diagnostic flow (S-07.6). */
@RestController
@RequiredArgsConstructor
public class StudentDiagnosticController implements StudentDiagnosticsApi {
    private final DiagnosticService diagnostics;

    @Override
    public DiagnosticCurrentResponse getCurrentDiagnostic() {
        return diagnostics.current();
    }

    @Override
    public StudentDiagnosticSession submitDiagnosticSelfReport(UUID id, DiagnosticSelfReportRequest request) {
        return diagnostics.selfReport(id, request.nodeIds());
    }

    @Override
    public StudentDiagnosticSession answerDiagnosticItem(UUID id, UUID itemId, DiagnosticAnswerRequest request) {
        return diagnostics.answer(id, itemId, request.answer());
    }

    @Override
    public StudentDiagnosticSession resumeDiagnostic(UUID id) {
        return diagnostics.resume(id);
    }
}
