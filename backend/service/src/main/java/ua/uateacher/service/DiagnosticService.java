package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.DiagnosticSessionResponse;
import ua.uateacher.contract.student.model.DiagnosticCurrentResponse;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.contract.student.model.StudentDiagnosticSession;

/** The diagnostic assessment (S-07.6, ARCH-01 §6.3). */
public interface DiagnosticService {
    /** The parent starts (or restarts) the diagnostic of an active enrollment. */
    DiagnosticSessionResponse start(UUID studentId, UUID enrollmentId);

    List<DiagnosticSessionResponse> list(UUID studentId);

    /** {@code curriculum.enrollment.changed}: a STARTED enrollment opens its diagnostic (D-73), once per message. */
    void onEnrollmentChanged(UUID messageId, UUID enrollmentId, String change);

    /** {@code assessment.diagnosticItem.generate}: write the session's next item, once per message. */
    void onGenerate(UUID messageId, UUID sessionId);

    /** The student's open session, if any. */
    DiagnosticCurrentResponse current();

    StudentDiagnosticSession selfReport(UUID sessionId, List<UUID> nodeIds);

    StudentDiagnosticSession answer(UUID sessionId, UUID itemId, ItemAnswer answer);

    StudentDiagnosticSession resume(UUID sessionId);
}
