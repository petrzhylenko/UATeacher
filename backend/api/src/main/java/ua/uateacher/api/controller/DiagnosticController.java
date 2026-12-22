package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.DiagnosticsApi;
import ua.uateacher.contract.model.DiagnosticSessionResponse;
import ua.uateacher.contract.model.StartDiagnosticRequest;
import ua.uateacher.service.DiagnosticService;

/** The parent's view of the diagnostic (S-07.6). */
@RestController
@RequiredArgsConstructor
public class DiagnosticController implements DiagnosticsApi {
    private final DiagnosticService diagnostics;

    @Override
    public List<DiagnosticSessionResponse> listDiagnostics(UUID id) {
        return diagnostics.list(id);
    }

    @Override
    public DiagnosticSessionResponse startDiagnostic(UUID id, StartDiagnosticRequest request) {
        return diagnostics.start(id, request.enrollmentId());
    }
}
