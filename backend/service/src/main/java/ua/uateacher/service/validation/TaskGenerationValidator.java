package ua.uateacher.service.validation;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;
import static ua.uateacher.common.exception.ExceptionUtils.throwIfInvalid;

import java.util.EnumSet;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.EnrollmentStatus;
import ua.uateacher.common.domain.MaterialKind;
import ua.uateacher.common.domain.MaterialStatus;
import ua.uateacher.common.domain.TaskMode;
import ua.uateacher.common.domain.TaskType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.TaskGenerationRequest;
import ua.uateacher.persistence.jpa.entity.Enrollment;
import ua.uateacher.persistence.jpa.entity.LearningMaterial;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.repository.EnrollmentRepository;
import ua.uateacher.persistence.jpa.repository.LearningMaterialRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.model.TaskGenerationCommand;

/** Checks of a task generation request (S-08.3, D-103): the lesson must belong to the enrollment's subject. */
@Component
@RequiredArgsConstructor
public class TaskGenerationValidator {
    static final int DEFAULT_DIFFICULTY = 3;
    private static final EnumSet<EnrollmentStatus> OPEN =
            EnumSet.of(EnrollmentStatus.ACTIVE, EnrollmentStatus.PENDING_CURRICULUM);

    private final StudentRepository students;
    private final EnrollmentRepository enrollments;
    private final LearningMaterialRepository materials;

    public TaskGenerationCommand validate(UUID studentId, TaskGenerationRequest r) {
        UUID householdId = RequestContext.householdId();
        Student student =
                students.findByIdAndHouseholdId(studentId, householdId).orElseThrow(() -> notFound("Student"));
        throwIfInvalid(Objects.isNull(r.enrollmentId()), "enrollmentId", "REQUIRED");
        throwIfInvalid(Objects.isNull(r.lessonMaterialId()), "lessonMaterialId", "REQUIRED");
        int difficulty = Objects.requireNonNullElse(r.difficulty(), DEFAULT_DIFFICULTY);
        throwIfInvalid(difficulty < 1 || difficulty > 5, "difficulty", "OUT_OF_RANGE");

        Enrollment e = enrollments
                .findById(r.enrollmentId())
                .filter(x -> x.getStudentId().equals(student.getId()))
                .orElseThrow(() -> notFound("Enrollment"));
        throwIf(!OPEN.contains(e.getStatus()), ErrorCode.INVALID_STATE, "Enrollment", e.getStatus());

        LearningMaterial lesson = materials
                .findByIdAndHouseholdId(r.lessonMaterialId(), householdId)
                .orElseThrow(() -> notFound("LearningMaterial"));
        throwIfInvalid(
                lesson.getKind() != MaterialKind.LESSON || Objects.nonNull(lesson.getParentMaterialId()),
                "lessonMaterialId",
                "NOT_A_LESSON");
        throwIf(lesson.getStatus() != MaterialStatus.ACTIVE, ErrorCode.INVALID_STATE, "Lesson", lesson.getStatus());
        throwIfInvalid(
                Objects.nonNull(lesson.getSubjectId()) && !lesson.getSubjectId().equals(e.getSubjectId()),
                "lessonMaterialId",
                "OTHER_SUBJECT");
        return new TaskGenerationCommand(
                student.getId(),
                e.getId(),
                lesson.getId(),
                TaskType.LESSON_EXERCISE,
                difficulty,
                Objects.requireNonNullElse(r.mode(), TaskMode.TRAINER));
    }
}
