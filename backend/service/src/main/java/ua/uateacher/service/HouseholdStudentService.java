package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.HouseholdStudentResponse;
import ua.uateacher.contract.model.StartEnrollmentRequest;
import ua.uateacher.contract.model.StudentEnrollmentResponse;

/** The household's students and their enrollments as the parent console lists and starts them. */
public interface HouseholdStudentService {
    List<HouseholdStudentResponse> list();

    /** Starts a {@code PENDING_CURRICULUM} enrollment with an active curriculum version (D-72, OQ-42). */
    StudentEnrollmentResponse startEnrollment(UUID enrollmentId, StartEnrollmentRequest request);
}
