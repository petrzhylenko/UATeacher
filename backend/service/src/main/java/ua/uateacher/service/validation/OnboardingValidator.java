package ua.uateacher.service.validation;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.AvailabilityKind;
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

/**
 * Rules of the onboarding steps (ARCH-11 §3). Each method returns the field errors instead of throwing: a draft is
 * saved even when invalid (D-76), and the same rules run again at finish. Field codes are translated by the UI.
 */
@Component
@RequiredArgsConstructor
public class OnboardingValidator {
    public static final int MIN_GRADE = 2;
    public static final int MAX_GRADE = 12;
    public static final int MIN_DAILY_CAP = 15;
    public static final int MAX_DAILY_CAP = 360;
    public static final int MIN_PASSWORD = 8;

    private static final Pattern NAME =
            Pattern.compile("[A-Za-zА-ЩЬЮЯҐЄІЇа-щьюяґєії]+(?:[ʼ-][A-Za-zА-ЩЬЮЯҐЄІЇа-щьюяґєії]+)*");
    private static final Pattern USERNAME = Pattern.compile("[a-z][a-z0-9._-]{2,31}");
    private static final Pattern ACADEMIC_YEAR = Pattern.compile("(\\d{4})/(\\d{4})");
    /** A small built-in list of common passwords (OQ-46); not a breach database. */
    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "12345678",
            "123456789",
            "1234567890",
            "87654321",
            "11111111",
            "00000000",
            "password",
            "password1",
            "qwertyui",
            "qwerty123",
            "qwertyuiop",
            "asdfghjk",
            "iloveyou",
            "11223344",
            "12341234",
            "abcd1234",
            "abc12345",
            "zaq12wsx",
            "1q2w3e4r",
            "1qaz2wsx",
            "q1w2e3r4",
            "football",
            "sunshine",
            "princess",
            "admin123",
            "welcome1",
            "passw0rd",
            "letmein1",
            "ukraine1",
            "ukraina1",
            "slavaukraini",
            "kyiv2026",
            "uateacher",
            "student1",
            "school12",
            "shkola123");

    private final SubjectRepository subjects;
    private final CurriculumSubjectRepository curriculumSubjects;
    private final DocumentRepository documents;
    private final UserAccountRepository accounts;
    private final ConsentCatalog consents;

    /** Apostrophe variants are stored as ʼ (U+02BC), spaces trimmed (ARCH-11 §3.1). */
    public static String normalizeName(String name) {
        return Objects.isNull(name) ? null : name.trim().replace('\'', 'ʼ').replace('’', 'ʼ');
    }

    public List<FieldViolation> student(StudentStepData d) {
        List<FieldViolation> v = new ArrayList<>();
        String first = normalizeName(d.firstName());
        if (!StringUtils.hasText(first)) v.add(new FieldViolation("firstName", "REQUIRED"));
        else name(v, "firstName", first);
        String last = normalizeName(d.lastName());
        if (StringUtils.hasText(last)) name(v, "lastName", last);
        if (Objects.isNull(d.currentGrade())) v.add(new FieldViolation("currentGrade", "REQUIRED"));
        else if (d.currentGrade() < MIN_GRADE || d.currentGrade() > MAX_GRADE)
            v.add(range("currentGrade", MIN_GRADE, MAX_GRADE));
        return v;
    }

    /**
     * @param password the new password, or null to keep the stored hash
     * @param hashStored whether a hash is already in the draft
     */
    public List<FieldViolation> credentials(String username, String password, boolean hashStored) {
        List<FieldViolation> v = new ArrayList<>();
        if (!StringUtils.hasText(username)) v.add(new FieldViolation("username", "REQUIRED"));
        else if (!USERNAME.matcher(username).matches()) v.add(new FieldViolation("username", "BAD_FORMAT"));
        else if (accounts.existsByUsername(username)) v.add(new FieldViolation("username", "USERNAME_TAKEN"));
        if (Objects.isNull(password)) {
            if (!hashStored) v.add(new FieldViolation("password", "REQUIRED"));
        } else {
            v.addAll(password(username, password));
        }
        return v;
    }

    /** Password policy OQ-46: at least 8 characters, not the username, not a common password; no rotation. */
    public List<FieldViolation> password(String username, String password) {
        if (password.length() < MIN_PASSWORD)
            return List.of(new FieldViolation("password", "PASSWORD_TOO_SHORT", Map.of("min", MIN_PASSWORD)));
        if (password.equalsIgnoreCase(username)) return List.of(new FieldViolation("password", "PASSWORD_IS_USERNAME"));
        if (COMMON_PASSWORDS.contains(password.toLowerCase()))
            return List.of(new FieldViolation("password", "PASSWORD_TOO_COMMON"));
        return List.of();
    }

    /** @param currentGrade the student's grade from step 1, or null if step 1 is not usable yet */
    public List<FieldViolation> subjects(UUID householdId, SubjectsStepData d, Integer currentGrade) {
        List<FieldViolation> v = new ArrayList<>();
        List<SubjectChoice> list = Objects.requireNonNullElse(d.subjects(), List.of());
        if (list.isEmpty()) v.add(new FieldViolation("subjects", "REQUIRED"));
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            SubjectChoice c = list.get(i);
            String at = "subjects[" + i + "].";
            Subject subject = StringUtils.hasText(c.subjectCode())
                    ? subjects.findByCode(c.subjectCode()).orElse(null)
                    : null;
            if (Objects.isNull(subject)) {
                v.add(new FieldViolation(
                        at + "subjectCode", StringUtils.hasText(c.subjectCode()) ? "UNKNOWN" : "REQUIRED"));
                continue;
            }
            if (!seen.add(subject.getCode())) v.add(new FieldViolation(at + "subjectCode", "DUPLICATE"));
            Integer grade = Objects.requireNonNullElse(c.grade(), currentGrade);
            if (Objects.isNull(grade)) {
                v.add(new FieldViolation(at + "grade", "REQUIRED"));
                continue;
            }
            int lo = Objects.isNull(currentGrade) ? MIN_GRADE : Math.max(1, currentGrade - 1);
            int hi = Objects.isNull(currentGrade) ? MAX_GRADE : Math.min(MAX_GRADE, currentGrade + 1);
            if (grade < lo || grade > hi) v.add(range(at + "grade", lo, hi));
            if (StringUtils.hasText(c.academicYear()) && !academicYear(c.academicYear()))
                v.add(new FieldViolation(at + "academicYear", "BAD_FORMAT"));
            if (Objects.nonNull(c.curriculumVersionId())
                    && curriculumSubjects.findEnrollable(householdId, subject.getId(), grade).stream()
                            .noneMatch(cs -> cs.getCurriculumVersionId().equals(c.curriculumVersionId())))
                v.add(new FieldViolation(at + "curriculumVersionId", "CURRICULUM_VERSION_NOT_ACTIVE"));
            if (Objects.nonNull(c.textbookDocumentId())
                    && documents.findTextbooks(householdId, subject.getId(), grade).stream()
                            .noneMatch(doc -> doc.getId().equals(c.textbookDocumentId())))
                v.add(new FieldViolation(at + "textbookDocumentId", "UNKNOWN"));
        }
        return v;
    }

    public List<FieldViolation> availability(AvailabilityStepData d) {
        List<FieldViolation> v = new ArrayList<>();
        int cap = Objects.requireNonNullElse(d.dailyLearningCapMinutes(), 180);
        if (cap < MIN_DAILY_CAP || cap > MAX_DAILY_CAP)
            v.add(range("dailyLearningCapMinutes", MIN_DAILY_CAP, MAX_DAILY_CAP));
        List<AvailabilityWindowData> windows = Objects.requireNonNullElse(d.windows(), List.of());
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < windows.size(); i++) {
            AvailabilityWindowData w = windows.get(i);
            String at = "windows[" + i + "].";
            if (Objects.isNull(w.weekday()) || w.weekday() < 1 || w.weekday() > 7) v.add(range(at + "weekday", 1, 7));
            if (Objects.isNull(w.kind())) v.add(new FieldViolation(at + "kind", "REQUIRED"));
            LocalTime start = time(v, at + "startTime", w.startTime());
            LocalTime end = time(v, at + "endTime", w.endTime());
            if (Objects.nonNull(start) && Objects.nonNull(end) && !end.isAfter(start))
                v.add(new FieldViolation(at + "endTime", "END_BEFORE_START"));
            else if (Objects.nonNull(start)
                    && Objects.nonNull(end)
                    && Objects.nonNull(w.weekday())
                    && Objects.nonNull(w.kind())) slots.add(new Slot(i, w.weekday(), w.kind(), start, end));
        }
        for (Slot a : slots)
            for (Slot b : slots)
                if (a.index < b.index
                        && a.weekday == b.weekday
                        && a.kind == b.kind
                        && a.start.isBefore(b.end)
                        && b.start.isBefore(a.end))
                    v.add(new FieldViolation("windows[" + b.index + "].startTime", "OVERLAP", Map.of("with", a.index)));
        if (windows.stream().noneMatch(w -> w.kind() == AvailabilityKind.LEARNING_AVAILABLE))
            v.add(new FieldViolation("windows", "NO_LEARNING_WINDOW"));
        Objects.requireNonNullElse(d.subjectCaps(), Map.<String, Integer>of()).forEach((code, minutes) -> {
            if (subjects.findByCode(code).isEmpty()) v.add(new FieldViolation("subjectCaps." + code, "UNKNOWN"));
            else if (Objects.isNull(minutes) || minutes < 1 || minutes > cap)
                v.add(range("subjectCaps." + code, 1, cap));
        });
        return v;
    }

    public List<FieldViolation> consents(ConsentsStepData d) {
        List<FieldViolation> v = new ArrayList<>();
        if (!Boolean.TRUE.equals(d.dataNoticeAcknowledged()))
            v.add(new FieldViolation("dataNoticeAcknowledged", "NOT_ACKNOWLEDGED"));
        else if (!consents.dataNoticeVersion().equals(d.dataNoticeVersion()))
            v.add(new FieldViolation("dataNoticeVersion", "OUTDATED"));
        List<ConsentChoice> granted = Objects.requireNonNullElse(d.granted(), List.of());
        Set<Object> seen = new HashSet<>();
        for (int i = 0; i < granted.size(); i++) {
            ConsentChoice c = granted.get(i);
            String at = "granted[" + i + "].";
            if (Objects.isNull(c.type())) v.add(new FieldViolation(at + "type", "REQUIRED"));
            else if (!seen.add(c.type())) v.add(new FieldViolation(at + "type", "DUPLICATE"));
            else if (!consents.textVersion(c.type()).equals(c.textVersion()))
                v.add(new FieldViolation(at + "textVersion", "OUTDATED"));
        }
        return v;
    }

    private record Slot(int index, int weekday, AvailabilityKind kind, LocalTime start, LocalTime end) {}

    private static void name(List<FieldViolation> v, String field, String value) {
        if (value.length() > 50) v.add(new FieldViolation(field, "TOO_LONG", Map.of("max", 50)));
        else if (!NAME.matcher(value).matches()) v.add(new FieldViolation(field, "BAD_FORMAT"));
    }

    private static LocalTime time(List<FieldViolation> v, String field, String value) {
        if (!StringUtils.hasText(value)) {
            v.add(new FieldViolation(field, "REQUIRED"));
            return null;
        }
        try {
            if (!value.matches("\\d{2}:\\d{2}")) throw new DateTimeParseException("HH:mm", value, 0);
            return LocalTime.parse(value);
        } catch (DateTimeParseException e) {
            v.add(new FieldViolation(field, "BAD_FORMAT"));
            return null;
        }
    }

    private static boolean academicYear(String value) {
        var m = ACADEMIC_YEAR.matcher(value);
        return m.matches() && Integer.parseInt(m.group(2)) == Integer.parseInt(m.group(1)) + 1;
    }

    private static FieldViolation range(String field, int min, int max) {
        return new FieldViolation(field, "OUT_OF_RANGE", Map.of("min", min, "max", max));
    }
}
