package ua.uateacher.service.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ua.uateacher.common.domain.AvailabilityKind;
import ua.uateacher.common.domain.ConsentType;
import ua.uateacher.common.exception.FieldViolation;
import ua.uateacher.contract.model.AvailabilityStepData;
import ua.uateacher.contract.model.AvailabilityWindowData;
import ua.uateacher.contract.model.ConsentChoice;
import ua.uateacher.contract.model.ConsentsStepData;
import ua.uateacher.contract.model.StudentStepData;
import ua.uateacher.contract.model.SubjectChoice;
import ua.uateacher.contract.model.SubjectsStepData;
import ua.uateacher.persistence.jpa.entity.Subject;
import ua.uateacher.persistence.jpa.repository.CurriculumSubjectRepository;
import ua.uateacher.persistence.jpa.repository.DocumentRepository;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.support.ConsentCatalog;

/** Field rules of ARCH-11 §3.1–§3.5. */
class OnboardingValidatorTest {
    SubjectRepository subjects = mock(SubjectRepository.class);
    UserAccountRepository accounts = mock(UserAccountRepository.class);
    OnboardingValidator validator;

    @BeforeEach
    void setUp() {
        when(subjects.findByCode(anyString())).thenReturn(Optional.empty());
        when(subjects.findByCode("MATH"))
                .thenReturn(Optional.of(
                        Subject.builder().id(UUID.randomUUID()).code("MATH").build()));
        validator = new OnboardingValidator(
                subjects,
                mock(CurriculumSubjectRepository.class),
                mock(DocumentRepository.class),
                accounts,
                new ConsentCatalog());
    }

    @Test
    void studentNamesAndGrade() {
        assertThat(codes(validator.student(new StudentStepData("Олеся", "Марʼяненко-Коваль", null, 4))))
                .isEmpty();
        assertThat(codes(validator.student(new StudentStepData("Olesia", null, null, 2))))
                .isEmpty();
        assertThat(codes(validator.student(new StudentStepData(" ", null, null, null))))
                .containsExactly("firstName:REQUIRED", "currentGrade:REQUIRED");
        assertThat(codes(validator.student(new StudentStepData("Оле5я", "-Коваль", null, 13))))
                .containsExactly("firstName:BAD_FORMAT", "lastName:BAD_FORMAT", "currentGrade:OUT_OF_RANGE");
        assertThat(OnboardingValidator.normalizeName(" Мар'яна ")).isEqualTo("Марʼяна");
    }

    @Test
    void credentialsPolicy() {
        when(accounts.existsByUsername("taken")).thenReturn(true);
        assertThat(codes(validator.credentials("olesia", "дуже-довге-гасло", false)))
                .isEmpty();
        assertThat(codes(validator.credentials("olesia", null, true)))
                .as("hash kept")
                .isEmpty();
        assertThat(codes(validator.credentials("olesia", null, false))).containsExactly("password:REQUIRED");
        assertThat(codes(validator.credentials("Olesia", "дуже-довге-гасло", false)))
                .containsExactly("username:BAD_FORMAT");
        assertThat(codes(validator.credentials("taken", "дуже-довге-гасло", false)))
                .containsExactly("username:USERNAME_TAKEN");
        assertThat(codes(validator.credentials("olesia", "short", false)))
                .containsExactly("password:PASSWORD_TOO_SHORT");
        assertThat(codes(validator.credentials("olesia123", "OLESIA123", false)))
                .containsExactly("password:PASSWORD_IS_USERNAME");
        assertThat(codes(validator.credentials("olesia", "qwerty123", false)))
                .containsExactly("password:PASSWORD_TOO_COMMON");
    }

    @Test
    void subjectGradesAroundTheCurrentGrade() {
        UUID h = UUID.randomUUID();
        assertThat(codes(validator.subjects(h, new SubjectsStepData(List.of()), 4)))
                .containsExactly("subjects:REQUIRED");
        assertThat(codes(validator.subjects(
                        h,
                        new SubjectsStepData(List.of(
                                new SubjectChoice("MATH", 5, "2026/2027", null, null),
                                new SubjectChoice("MATH", 4, null, null, null),
                                new SubjectChoice("PHYSICS", 4, null, null, null))),
                        4)))
                .containsExactly("subjects[1].subjectCode:DUPLICATE", "subjects[2].subjectCode:UNKNOWN");
        assertThat(codes(validator.subjects(
                        h, new SubjectsStepData(List.of(new SubjectChoice("MATH", 6, "2026/2028", null, null))), 4)))
                .containsExactly("subjects[0].grade:OUT_OF_RANGE", "subjects[0].academicYear:BAD_FORMAT");
    }

    @Test
    void availabilityWindows() {
        var learn = AvailabilityKind.LEARNING_AVAILABLE;
        var school = AvailabilityKind.UNAVAILABLE;
        assertThat(codes(validator.availability(new AvailabilityStepData(
                        List.of(w(1, "08:30", "14:00", school), w(1, "13:00", "18:00", learn)),
                        180,
                        Map.of("MATH", 60)))))
                .as("windows of different kinds may overlap")
                .isEmpty();
        assertThat(codes(validator.availability(new AvailabilityStepData(
                        List.of(
                                w(1, "15:00", "16:00", learn),
                                w(1, "15:59", "17:00", learn),
                                w(2, "16:00", "15:00", learn)),
                        400,
                        Map.of("MATH", 500, "ART", 10)))))
                .containsExactlyInAnyOrder(
                        "dailyLearningCapMinutes:OUT_OF_RANGE",
                        "windows[2].endTime:END_BEFORE_START",
                        "windows[1].startTime:OVERLAP",
                        "subjectCaps.MATH:OUT_OF_RANGE",
                        "subjectCaps.ART:UNKNOWN");
        assertThat(codes(validator.availability(
                        new AvailabilityStepData(List.of(w(8, "9:00", "10:00", school)), null, null))))
                .containsExactlyInAnyOrder(
                        "windows[0].weekday:OUT_OF_RANGE",
                        "windows[0].startTime:BAD_FORMAT",
                        "windows:NO_LEARNING_WINDOW");
    }

    @Test
    void consentsNeedOnlyTheDataNotice() {
        String v = ConsentCatalog.TEXT_VERSION;
        String notice = ConsentCatalog.DATA_NOTICE_VERSION;
        assertThat(codes(validator.consents(new ConsentsStepData(List.of(), true, notice))))
                .isEmpty();
        assertThat(codes(validator.consents(new ConsentsStepData(List.of(), false, notice))))
                .containsExactly("dataNoticeAcknowledged:NOT_ACKNOWLEDGED");
        assertThat(codes(validator.consents(new ConsentsStepData(
                        List.of(
                                new ConsentChoice(ConsentType.MICROPHONE, v),
                                new ConsentChoice(ConsentType.MICROPHONE, v),
                                new ConsentChoice(ConsentType.CAMERA_READING, "old")),
                        true,
                        "old"))))
                .containsExactly(
                        "dataNoticeVersion:OUTDATED", "granted[1].type:DUPLICATE", "granted[2].textVersion:OUTDATED");
    }

    private static AvailabilityWindowData w(int day, String start, String end, AvailabilityKind kind) {
        return new AvailabilityWindowData(day, start, end, kind);
    }

    private static List<String> codes(List<FieldViolation> v) {
        return v.stream().map(f -> f.field() + ":" + f.code()).toList();
    }
}
